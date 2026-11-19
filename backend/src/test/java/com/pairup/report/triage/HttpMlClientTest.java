package com.pairup.report.triage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Bộ gọi ml-service thật (HttpMlClient) với một máy chủ giả bằng JDK HttpServer: không cần Docker hay ml-service. */
class HttpMlClientTest {

    private HttpServer server;
    private final AtomicReference<String> lastBody = new AtomicReference<>();
    private final AtomicReference<String> lastContentType = new AtomicReference<>();
    private final AtomicReference<String> lastPath = new AtomicReference<>();

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    private HttpMlClient clientFor(int status, String responseBody, long delayMillis) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            lastPath.set(exchange.getRequestURI().getPath());
            lastContentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
            lastBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            try {
                Thread.sleep(delayMillis);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        return new HttpMlClient(settings("http://127.0.0.1:" + server.getAddress().getPort(), Duration.ofSeconds(2)), JsonMapper.builder().build());
    }

    private static MlSettings settings(String baseUrl, Duration readTimeout) {
        return new MlSettings("http", baseUrl, Duration.ofSeconds(1), readTimeout, 200, "");
    }

    private static final String GOOD = "{\"modelVersion\":\"logreg-v1\",\"results\":[{\"language\":\"vi\",\"score\":0.781,\"label\":\"TOXIC\"},{\"language\":\"en\",\"score\":0.002,\"label\":\"OK\"}]}";

    @Test
    @DisplayName("Gửi POST /classify với {texts} UTF-8 và đọc kết quả theo đúng thứ tự")
    void sendsTextsAndParsesResults() throws Exception {
        HttpMlClient client = clientFor(200, GOOD, 0);

        MlClient.Response r = client.classify(List.of("Bạn thật là ngu ngốc", "Thank you"));

        assertThat(lastPath.get()).isEqualTo("/classify");
        assertThat(lastContentType.get()).startsWith("application/json");
        assertThat(lastBody.get()).isEqualTo("{\"texts\":[\"Bạn thật là ngu ngốc\",\"Thank you\"]}");
        assertThat(r.modelVersion()).isEqualTo("logreg-v1");
        assertThat(r.results()).containsExactly(new MlClient.Result("vi", 0.781, "TOXIC"), new MlClient.Result("en", 0.002, "OK"));
    }

    @Test
    @DisplayName("Dấu / thừa ở cuối địa chỉ không làm hỏng đường dẫn")
    void trailingSlashInBaseUrl() throws Exception {
        clientFor(200, GOOD, 0);
        HttpMlClient client = new HttpMlClient(settings("http://127.0.0.1:" + server.getAddress().getPort() + "/", Duration.ofSeconds(2)), JsonMapper.builder().build());

        client.classify(List.of("a", "b"));

        assertThat(lastPath.get()).isEqualTo("/classify");
    }

    @Test
    @DisplayName("Mã khác 200 là MlException (lỗi tạm thời)")
    void non200IsAnError() throws Exception {
        HttpMlClient client = clientFor(503, "{\"detail\":\"Mô hình chưa được nạp\"}", 0);

        assertThatThrownBy(() -> client.classify(List.of("a", "b"))).isInstanceOf(MlException.class).hasMessageContaining("503");
    }

    @Test
    @DisplayName("Trả sai số kết quả, điểm ngoài 0..1, nhãn lạ, hoặc không phải JSON đều là lỗi, không tin bừa")
    void invalidResponsesAreRejected() throws Exception {
        assertThatThrownBy(() -> clientFor(200, "{\"results\":[{\"language\":\"en\",\"score\":0.1,\"label\":\"OK\"}]}", 0).classify(List.of("a", "b")))
                .isInstanceOf(MlException.class).hasMessageContaining("số kết quả");
        server.stop(0);
        assertThatThrownBy(() -> clientFor(200, "{\"results\":[{\"language\":\"en\",\"score\":1.5,\"label\":\"OK\"}]}", 0).classify(List.of("a")))
                .isInstanceOf(MlException.class).hasMessageContaining("không hợp lệ");
        server.stop(0);
        assertThatThrownBy(() -> clientFor(200, "{\"results\":[{\"language\":\"en\",\"score\":0.5,\"label\":\"MAYBE\"}]}", 0).classify(List.of("a")))
                .isInstanceOf(MlException.class).hasMessageContaining("không hợp lệ");
        server.stop(0);
        assertThatThrownBy(() -> clientFor(200, "<html>oops</html>", 0).classify(List.of("a")))
                .isInstanceOf(MlException.class);
        server.stop(0);
        assertThatThrownBy(() -> clientFor(200, "{\"results\":[{\"language\":\"en\",\"label\":\"OK\"}]}", 0).classify(List.of("a")))
                .isInstanceOf(MlException.class).hasMessageContaining("không hợp lệ");
    }

    @Test
    @DisplayName("ml-service trả quá chậm: quá hạn đọc là MlException")
    void readTimeout() throws Exception {
        clientFor(200, GOOD, 1500);
        HttpMlClient client = new HttpMlClient(settings("http://127.0.0.1:" + server.getAddress().getPort(), Duration.ofMillis(300)), JsonMapper.builder().build());

        assertThatThrownBy(() -> client.classify(List.of("a", "b"))).isInstanceOf(MlException.class);
    }

    @Test
    @DisplayName("Không nối được (ml-service chưa chạy) là MlException")
    void connectionRefused() throws Exception {
        clientFor(200, GOOD, 0);
        int deadPort = server.getAddress().getPort();
        server.stop(0);
        HttpMlClient client = new HttpMlClient(settings("http://127.0.0.1:" + deadPort, Duration.ofSeconds(1)), JsonMapper.builder().build());

        assertThatThrownBy(() -> client.classify(List.of("a"))).isInstanceOf(MlException.class).hasMessageContaining("Không gọi được");
    }
}

package com.pairup.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pairup.common.storage.CloudinaryImageStorage;
import com.pairup.common.storage.ImageStorageException;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Chạy THƯ VIỆN CLOUDINARY THẬT nhưng trỏ vào một máy chủ Cloudinary giả chạy ngay trong test (upload_prefix), nên không cần
 * tài khoản hay mạng. Kiểm tra được: đường dẫn gọi, tham số gửi đi, chữ ký (tính lại bằng api_secret để đối chiếu),
 * api_secret không bị gửi đi, và cách xử lý khi Cloudinary báo lỗi. KHÔNG kiểm tra được: Cloudinary thật có chấp nhận hay không
 * (cần khóa thật, phải thử tay một lần khi có tài khoản).
 */
class CloudinaryImageStorageTest {

    private static final String CLOUD = "democloud";
    private static final String KEY = "key123456";
    private static final String SECRET = "secret-rat-bi-mat-789";

    /** Một yêu cầu mà máy chủ giả đã nhận. */
    record Received(String path, String contentType, Map<String, String> fields, int fileBytes, String raw) {
    }

    private HttpServer server;
    private final List<Received> received = new CopyOnWriteArrayList<>();
    private volatile int status = 200;
    private volatile String responseBody;

    @BeforeEach
    void startFakeCloudinary() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] body = exchange.getRequestBody().readAllBytes();
            String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
            received.add(parse(exchange.getRequestURI().getPath(), contentType, body));
            byte[] reply = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, reply.length);
            exchange.getResponseBody().write(reply);
            exchange.close();
        });
        server.start();
        responseBody = "{\"public_id\":\"pairup-test/avatars/42\",\"version\":1712345678,"
                + "\"secure_url\":\"https://res.cloudinary.com/democloud/image/upload/v1712345678/pairup-test/avatars/42.jpg\"}";
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private CloudinaryImageStorage storage() {
        return new CloudinaryImageStorage(CLOUD, KEY, SECRET, "/pairup-test/", "http://127.0.0.1:" + server.getAddress().getPort());
    }

    /** Tách form multipart do thư viện gửi: lấy tên và giá trị từng trường, và cỡ phần tệp. */
    private static Received parse(String path, String contentType, byte[] body) {
        String raw = new String(body, StandardCharsets.ISO_8859_1);
        Map<String, String> fields = new HashMap<>();
        int fileBytes = 0;
        if (contentType != null && contentType.contains("boundary=")) {
            String boundary = "--" + contentType.substring(contentType.indexOf("boundary=") + 9).replace("\"", "");
            for (String part : raw.split(java.util.regex.Pattern.quote(boundary))) {
                int headEnd = part.indexOf("\r\n\r\n");
                if (headEnd < 0) {
                    continue;
                }
                String head = part.substring(0, headEnd);
                String value = part.substring(headEnd + 4);
                if (value.endsWith("\r\n")) {
                    value = value.substring(0, value.length() - 2);
                }
                var m = java.util.regex.Pattern.compile("name=\"([^\"]+)\"").matcher(head);
                if (!m.find()) {
                    continue;
                }
                if (head.contains("filename=")) {
                    fileBytes = value.length();
                } else {
                    fields.put(m.group(1), value);
                }
            }
        }
        return new Received(path, contentType, fields, fileBytes, raw);
    }

    /** Tính lại chữ ký theo quy tắc của Cloudinary: các tham số (trừ file, api_key, resource_type, cloud_name, signature) sắp theo tên, nối "k=v&", thêm api_secret, băm SHA-1. */
    private static String expectedSignature(Map<String, String> fields) throws Exception {
        var signed = new TreeMap<String, String>();
        fields.forEach((k, v) -> {
            if (!List.of("file", "api_key", "resource_type", "cloud_name", "signature").contains(k)) {
                signed.put(k, v);
            }
        });
        var parts = new ArrayList<String>();
        signed.forEach((k, v) -> parts.add(k + "=" + v));
        String toSign = String.join("&", parts) + SECRET;
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(toSign.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    @DisplayName("Tải ảnh: gọi đúng đường dẫn upload, tên ảnh có thư mục gốc, ghi đè, chữ ký đúng, api_secret không bị gửi đi; trả secure_url")
    void uploadRequestIsCorrect() throws Exception {
        byte[] jpeg = new byte[3000];
        java.util.Arrays.fill(jpeg, (byte) 0x55);

        String url = storage().upload("avatars/42", jpeg);

        assertThat(url).isEqualTo("https://res.cloudinary.com/democloud/image/upload/v1712345678/pairup-test/avatars/42.jpg");
        assertThat(received).hasSize(1);
        Received r = received.get(0);
        assertThat(r.path()).isEqualTo("/v1_1/" + CLOUD + "/image/upload");
        assertThat(r.fields()).containsEntry("public_id", "pairup-test/avatars/42")      // thư mục gốc đã bỏ dấu / thừa
                .containsEntry("overwrite", "true")
                .containsEntry("invalidate", "true")
                .containsEntry("api_key", KEY)
                .containsKey("timestamp")
                .containsKey("signature");
        assertThat(r.fileBytes()).isEqualTo(3000);
        assertThat(r.fields().get("signature")).as("chữ ký").isEqualTo(expectedSignature(r.fields()));
        assertThat(r.raw()).as("api_secret không được gửi đi").doesNotContain(SECRET);
    }

    @Test
    @DisplayName("Xóa ảnh: gọi destroy với đúng public_id và chữ ký đúng")
    void deleteRequestIsCorrect() throws Exception {
        responseBody = "{\"result\":\"ok\"}";

        storage().delete("avatars/42");

        Received r = received.get(0);
        assertThat(r.path()).isEqualTo("/v1_1/" + CLOUD + "/image/destroy");
        assertThat(r.fields()).containsEntry("public_id", "pairup-test/avatars/42").containsEntry("api_key", KEY);
        assertThat(r.fields().get("signature")).isEqualTo(expectedSignature(r.fields()));
        assertThat(r.raw()).doesNotContain(SECRET);
    }

    @Test
    @DisplayName("Xóa ảnh không tồn tại ('not found') vẫn là thành công")
    void deleteNotFoundIsFine() {
        responseBody = "{\"result\":\"not found\"}";

        storage().delete("avatars/999");

        assertThat(received).hasSize(1);
    }

    @Test
    @DisplayName("Cloudinary từ chối (sai chữ ký / hết hạn mức): ném ImageStorageException, thông báo KHÔNG chứa api_secret")
    void rejectionBecomesStorageException() {
        status = 401;
        responseBody = "{\"error\":{\"message\":\"Invalid Signature\"}}";

        assertThatThrownBy(() -> storage().upload("avatars/42", new byte[100]))
                .isInstanceOf(ImageStorageException.class)
                .satisfies(e -> {
                    assertThat(e.getMessage()).doesNotContain(SECRET);
                    assertThat(String.valueOf(e.getCause())).doesNotContain(SECRET);
                });
    }

    @Test
    @DisplayName("Cloudinary lỗi 500 khi xóa: ném ImageStorageException")
    void deleteServerErrorBecomesStorageException() {
        status = 500;
        responseBody = "{\"error\":{\"message\":\"Internal\"}}";

        assertThatThrownBy(() -> storage().delete("avatars/42")).isInstanceOf(ImageStorageException.class);
    }

    @Test
    @DisplayName("Cloudinary trả 200 nhưng thiếu secure_url: ném ImageStorageException (không trả URL rỗng)")
    void missingUrlIsAnError() {
        responseBody = "{\"public_id\":\"x\"}";

        assertThatThrownBy(() -> storage().upload("avatars/42", new byte[100])).isInstanceOf(ImageStorageException.class);
    }

    @Test
    @DisplayName("Không kết nối được (máy chủ tắt): ném ImageStorageException, không treo")
    void unreachableServer() {
        server.stop(0);

        long start = System.nanoTime();
        assertThatThrownBy(() -> storage().upload("avatars/42", new byte[100])).isInstanceOf(ImageStorageException.class);

        assertThat((System.nanoTime() - start) / 1_000_000_000L).isLessThan(30);
    }

    @Test
    @DisplayName("Thiếu cloud name / api key / api secret: dừng ngay khi khởi tạo với thông báo rõ ràng")
    void missingCredentialsFailFast() {
        assertThatThrownBy(() -> new CloudinaryImageStorage("", KEY, SECRET, "f", ""))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("CLOUDINARY_CLOUD_NAME");
        assertThatThrownBy(() -> new CloudinaryImageStorage(CLOUD, "", SECRET, "f", ""))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new CloudinaryImageStorage(CLOUD, KEY, " ", "f", ""))
                .isInstanceOf(IllegalStateException.class);
    }
}

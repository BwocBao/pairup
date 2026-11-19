package com.pairup.report.triage;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Gọi ml-service qua HTTP: {@code POST {baseUrl}/classify} với {@code {"texts": [...]}}, nhận {@code {"modelVersion", "results": [{language, score, label}]}}.
 * Nội dung tin chat được gửi tới ml-service chạy NỘI BỘ (cùng mạng Docker), không ra ngoài Internet. Không có xác thực vì ml-service không mở cổng ra ngoài.
 */
public class HttpMlClient implements MlClient {

    private final HttpClient http;
    private final URI classifyUri;
    private final Duration readTimeout;
    private final JsonMapper json;

    public HttpMlClient(MlSettings settings, JsonMapper json) {
        this.http = HttpClient.newBuilder().connectTimeout(settings.connectTimeout()).build();
        String base = settings.baseUrl().endsWith("/") ? settings.baseUrl().substring(0, settings.baseUrl().length() - 1) : settings.baseUrl();
        this.classifyUri = URI.create(base + "/classify");
        this.readTimeout = settings.readTimeout();
        this.json = json;
    }

    @Override
    public Response classify(List<String> texts) {
        String body = json.writeValueAsString(Map.of("texts", texts));
        HttpRequest request = HttpRequest.newBuilder(classifyUri).timeout(readTimeout)
                .header("Content-Type", "application/json; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new MlException("Không gọi được ml-service: " + e, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MlException("Bị ngắt khi gọi ml-service", e);
        }
        if (response.statusCode() != 200) {
            throw new MlException("ml-service trả mã " + response.statusCode());
        }
        return parse(response.body(), texts.size());
    }

    /** Đọc và KIỂM TRA câu trả lời: đúng số kết quả, điểm trong 0..1, nhãn hợp lệ. Sai là lỗi (không tin bừa vào dữ liệu từ bên ngoài). */
    private Response parse(String body, int expected) {
        JsonNode root;
        try {
            root = json.readTree(body);
        } catch (RuntimeException e) {
            throw new MlException("ml-service trả nội dung không phải JSON", e);
        }
        JsonNode array = root.path("results");
        if (!array.isArray() || array.size() != expected) {
            throw new MlException("ml-service trả sai số kết quả (cần " + expected + ")");
        }
        List<Result> results = new ArrayList<>(expected);
        for (JsonNode n : array) {
            double score = n.path("score").asDouble(-1);
            String label = n.path("label").asString("");
            String language = n.path("language").asString("");
            if (score < 0 || score > 1 || !(label.equals("TOXIC") || label.equals("OK"))) {
                throw new MlException("ml-service trả kết quả không hợp lệ: " + n);
            }
            results.add(new Result(language, score, label));
        }
        return new Response(root.path("modelVersion").asString(""), results);
    }
}

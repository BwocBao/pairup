package com.pairup.support;

import com.jayway.jsonpath.JsonPath;
import com.jayway.jsonpath.PathNotFoundException;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * Máy khách HTTP cho test: gửi yêu cầu THẬT tới server đang chạy trên cổng ngẫu nhiên (đi qua cả Spring Security,
 * bộ lọc JWT, xử lý lỗi, giống hệt app thật). Dùng HttpClient có sẵn của Java, không phụ thuộc thư viện test web.
 */
public final class Api {

    /** Kết quả một yêu cầu: mã HTTP, nội dung và header phản hồi (đọc cookie, CORS...). */
    public record Resp(int status, String body, java.net.http.HttpHeaders headers) {

        public Resp(int status, String body) {
            this(status, body, java.net.http.HttpHeaders.of(Map.of(), (a, b) -> true));
        }

        /** Giá trị đầu tiên của một header phản hồi (không phân biệt hoa thường); null nếu không có. */
        public String header(String name) {
            return headers.firstValue(name).orElse(null);
        }

        /** Mọi giá trị của một header phản hồi (ví dụ nhiều dòng Set-Cookie). */
        public java.util.List<String> headerValues(String name) {
            return headers.allValues(name);
        }

        /** Đọc một giá trị trong JSON theo JsonPath, ví dụ at("$.user.email"). */
        public <T> T at(String jsonPath) {
            return JsonPath.read(body, jsonPath);
        }

        public boolean has(String jsonPath) {
            try {
                JsonPath.read(body, jsonPath);
                return true;
            } catch (PathNotFoundException | IllegalArgumentException e) {
                return false;
            }
        }

        /** Mã lỗi nghiệp vụ ("code" trong ErrorResponse), ví dụ INVALID_CREDENTIALS. */
        public String code() {
            return at("$.code");
        }

        public String message() {
            return at("$.message");
        }
    }

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final String base;

    public Api(int port) {
        this.base = "http://127.0.0.1:" + port;
    }

    public Resp get(String path, String token) {
        return send("GET", path, null, token, Map.of());
    }

    public Resp get(String path) {
        return send("GET", path, null, null, Map.of());
    }

    public Resp post(String path, String json) {
        return send("POST", path, json, null, Map.of());
    }

    public Resp post(String path, String json, String token) {
        return send("POST", path, json, token, Map.of());
    }

    public Resp put(String path, String json, String token) {
        return send("PUT", path, json, token, Map.of());
    }

    public Resp delete(String path, String token) {
        return send("DELETE", path, null, token, Map.of());
    }

    /** Tải một tệp lên bằng multipart/form-data (như app Android gửi ảnh), phần có tên {@code partName}. */
    public Resp postMultipart(String path, String partName, String fileName, String contentType, byte[] content,
                              String token) {
        String boundary = "----pairup" + System.nanoTime();
        var out = new java.io.ByteArrayOutputStream();
        try {
            final String crlf = "\r\n";
            out.write(("--" + boundary + crlf
                    + "Content-Disposition: form-data; name=\"" + partName + "\"; filename=\"" + fileName + "\"" + crlf
                    + "Content-Type: " + contentType + crlf + crlf).getBytes(StandardCharsets.UTF_8));
            out.write(content);
            out.write((crlf + "--" + boundary + "--" + crlf).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + path))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray()));
        if (token != null) {
            b.header("Authorization", "Bearer " + token);
        }
        try {
            HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Resp(r.statusCode(), r.body(), r.headers());
        } catch (IOException e) {
            throw new IllegalStateException("Tải tệp thất bại: " + path, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** Gửi tùy ý, kể cả header thô (để thử "Authorization" sai kiểu) và nội dung không phải JSON. */
    public Resp send(String method, String path, String body, String bearerToken, Map<String, String> headers) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + path))
                .timeout(Duration.ofSeconds(30))
                .method(method, body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        boolean customContentType = headers.keySet().stream().anyMatch("Content-Type"::equalsIgnoreCase);
        if (body != null && !customContentType) {
            b.header("Content-Type", "application/json");
        }
        if (bearerToken != null) {
            b.header("Authorization", "Bearer " + bearerToken);
        }
        headers.forEach(b::header);
        try {
            HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Resp(r.statusCode(), r.body(), r.headers());
        } catch (IOException e) {
            throw new IllegalStateException("Gửi yêu cầu thất bại: " + method + " " + path, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}

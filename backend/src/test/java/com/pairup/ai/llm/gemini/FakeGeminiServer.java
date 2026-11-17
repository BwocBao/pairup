package com.pairup.ai.llm.gemini;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Máy chủ Gemini GIẢ cho test (JDK HttpServer, không cần Docker hay mạng): nhận {@code POST /v1beta/models/{model}:generateContent}, ghi lại yêu cầu (đường dẫn, header, nội dung)
 * và trả lời theo kịch bản đã đặt cho từng mô hình. Hết kịch bản thì trả 200 với một lời đáp mặc định.
 */
final class FakeGeminiServer implements AutoCloseable {

    /** Một yêu cầu đã nhận. */
    record Recorded(String model, String path, String query, Map<String, String> headers, String body) {
        JsonNode json() {
            return JsonMapper.builder().build().readTree(body);
        }
    }

    /** Một câu trả lời đã đặt: mã HTTP, nội dung, độ trễ trước khi trả (mili giây). */
    record Reply(int status, String body, long delayMs) {
    }

    private final HttpServer server;
    private final List<Recorded> requests = new CopyOnWriteArrayList<>();
    private final Map<String, Deque<Reply>> scripts = new ConcurrentHashMap<>();

    FakeGeminiServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/v1beta/models/", this::handle);
        server.start();
    }

    String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/v1beta";
    }

    /** Đặt các câu trả lời lần lượt cho {@code model} (mỗi yêu cầu lấy một câu). */
    void script(String model, Reply... replies) {
        scripts.computeIfAbsent(model, k -> new ConcurrentLinkedDeque<>()).addAll(List.of(replies));
    }

    List<Recorded> requests() {
        return new ArrayList<>(requests);
    }

    List<Recorded> requestsTo(String model) {
        return requests.stream().filter(r -> r.model().equals(model)).toList();
    }

    private void handle(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        String query = ex.getRequestURI().getRawQuery();
        String name = path.substring(path.lastIndexOf('/') + 1);
        String model = name.contains(":") ? name.substring(0, name.indexOf(':')) : name;
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        Map<String, String> headers = new ConcurrentHashMap<>();
        ex.getRequestHeaders().forEach((k, v) -> headers.put(k.toLowerCase(), String.join(",", v)));
        requests.add(new Recorded(model, path, query, headers, body));

        Deque<Reply> queue = scripts.get(model);
        Reply reply = queue == null ? null : queue.pollFirst();
        if (reply == null) {
            reply = new Reply(200, ok("Default reply."), 0);
        }
        if (reply.delayMs() > 0) {
            try {
                Thread.sleep(reply.delayMs());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        byte[] out = reply.body().getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json; charset=UTF-8");
        try {
            ex.sendResponseHeaders(reply.status(), out.length);
            ex.getResponseBody().write(out);
        } catch (IOException e) {
            // máy khách đã bỏ (quá hạn): bỏ qua
        } finally {
            ex.close();
        }
    }

    // ------------------------------------------------------------------ câu trả lời mẫu

    static Reply okReply(String text) {
        return new Reply(200, ok(text), 0);
    }

    static String ok(String text) {
        String quoted = JsonMapper.builder().build().writeValueAsString(text);
        return "{\"candidates\":[{\"content\":{\"role\":\"model\",\"parts\":[{\"text\":" + quoted + ",\"thoughtSignature\":\"abc\"}]},\"finishReason\":\"STOP\",\"index\":0}],"
                + "\"usageMetadata\":{\"promptTokenCount\":28,\"candidatesTokenCount\":23,\"totalTokenCount\":51}}";
    }

    static Reply error(int status, String message) {
        String quoted = JsonMapper.builder().build().writeValueAsString(message);
        return new Reply(status, "{\"error\":{\"code\":" + status + ",\"message\":" + quoted + ",\"status\":\"X\"}}", 0);
    }

    static Reply slow(long delayMs, String text) {
        return new Reply(200, ok(text), delayMs);
    }

    private volatile boolean closed;

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            server.stop(0);
        }
    }
}

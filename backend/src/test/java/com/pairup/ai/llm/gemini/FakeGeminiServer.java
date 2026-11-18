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

    /**
     * Một câu trả lời đã đặt: mã HTTP, nội dung, độ trễ trước khi trả (mili giây). Nếu {@code sse} khác null thì trả LUỒNG sự kiện ({@code text/event-stream}): mỗi phần tử là JSON của một
     * sự kiện, cách nhau {@code gapMs}; {@code hangAfter} thì sau sự kiện cuối cứ treo (không đóng) để thử quá hạn giữa chừng.
     */
    record Reply(int status, String body, long delayMs, List<String> sse, long gapMs, boolean hangAfter) {
        Reply(int status, String body, long delayMs) {
            this(status, body, delayMs, null, 0, false);
        }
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
        if (reply.sse() != null) {
            stream(ex, reply);
            return;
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

    private void stream(HttpExchange ex, Reply reply) throws IOException {
        ex.getResponseHeaders().add("Content-Type", "text/event-stream");
        try {
            ex.sendResponseHeaders(200, 0);                   // 0 = chunked: gửi dần
            var out = ex.getResponseBody();
            for (int i = 0; i < reply.sse().size(); i++) {
                if (i > 0 && reply.gapMs() > 0) {
                    Thread.sleep(reply.gapMs());
                }
                out.write(("data: " + reply.sse().get(i) + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
            if (reply.hangAfter()) {
                Thread.sleep(4000);
            }
        } catch (IOException e) {
            // máy khách đã bỏ (quá hạn hoặc tự ngắt): bỏ qua
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            ex.close();
        }
    }

    // ------------------------------------------------------------------ câu trả lời mẫu

    /** Sự kiện luồng mang một đoạn chữ. */
    static String chunk(String text) {
        String quoted = JsonMapper.builder().build().writeValueAsString(text);
        return "{\"candidates\":[{\"content\":{\"role\":\"model\",\"parts\":[{\"text\":" + quoted + "}]},\"index\":0}]}";
    }

    /** Sự kiện luồng cuối: có finishReason và usageMetadata (như Gemini thật). */
    static String lastChunk(String text) {
        String quoted = JsonMapper.builder().build().writeValueAsString(text);
        return "{\"candidates\":[{\"content\":{\"role\":\"model\",\"parts\":[{\"text\":" + quoted + "}]},\"finishReason\":\"STOP\",\"index\":0}],"
                + "\"usageMetadata\":{\"promptTokenCount\":28,\"candidatesTokenCount\":23,\"totalTokenCount\":51}}";
    }

    /** Luồng các đoạn chữ cách nhau {@code gapMs}; đoạn cuối mang usageMetadata. Không có chữ nào thì chỉ có sự kiện cuối rỗng. */
    static Reply sse(long gapMs, String... texts) {
        List<String> events = new ArrayList<>();
        for (int i = 0; i < texts.length - 1; i++) {
            events.add(chunk(texts[i]));
        }
        events.add(lastChunk(texts.length == 0 ? "" : texts[texts.length - 1]));
        return new Reply(200, "", 0, events, gapMs, false);
    }

    /** Luồng gồm các sự kiện thô do test tự dựng. */
    static Reply sseRaw(String... eventJson) {
        return new Reply(200, "", 0, List.of(eventJson), 0, false);
    }

    /** Một đoạn chữ rồi treo (không bao giờ kết thúc luồng). */
    static Reply sseThenHang(String text) {
        return new Reply(200, "", 0, List.of(chunk(text)), 0, true);
    }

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

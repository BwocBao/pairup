package com.pairup.support;

import java.net.URI;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/**
 * Client STOMP viết tay cho test: mở WebSocket thật tới server rồi gửi/nhận từng KHUNG chữ y như app Android sẽ làm.
 * Cố ý không dùng WebSocketStompClient của Spring để (1) thấy đúng nội dung khung ERROR và mã đóng kết nối mà app sẽ nhận,
 * (2) kiểm tra được cả những khung "sai luật" mà thư viện thật không cho gửi.
 *
 * Một khung STOMP = dòng lệnh, các dòng header "tên:giá trị", một dòng trống, nội dung, rồi ký tự NUL (\0) kết thúc.
 */
public final class RawStomp implements AutoCloseable {

    /** Một khung STOMP nhận từ server. */
    public record Frame(String command, Map<String, String> headers, String body) {
        public String header(String name) {
            return headers.get(name);
        }
    }

    private final WebSocketSession session;
    private final BlockingQueue<Frame> frames = new LinkedBlockingQueue<>();
    private final CountDownLatch closedLatch = new CountDownLatch(1);
    private volatile CloseStatus closeStatus;

    private RawStomp(URI uri) throws Exception {
        var handler = new TextWebSocketHandler() {
            @Override
            protected void handleTextMessage(WebSocketSession s, TextMessage message) {
                Frame frame = parse(message.getPayload());
                if (frame != null) {
                    frames.add(frame);
                }
            }

            @Override
            public void afterConnectionClosed(WebSocketSession s, CloseStatus status) {
                closeStatus = status;
                closedLatch.countDown();
            }
        };
        this.session = new StandardWebSocketClient()
                .execute(handler, new WebSocketHttpHeaders(), uri).get(10, TimeUnit.SECONDS);
    }

    /** Chỉ BẮT TAY WebSocket (chưa gửi CONNECT). Bắt tay bị từ chối thì ném ngoại lệ. */
    public static RawStomp open(int port) throws Exception {
        return new RawStomp(URI.create("ws://127.0.0.1:" + port + "/ws"));
    }

    // ------------------------------------------------------------------ gửi

    public void send(String command, Map<String, String> headers, String body) throws Exception {
        StringBuilder sb = new StringBuilder(command).append('\n');
        headers.forEach((k, v) -> sb.append(k).append(':').append(v).append('\n'));
        sb.append('\n').append(body == null ? "" : body).append('\0');
        session.sendMessage(new TextMessage(sb.toString()));
    }

    /** Gửi CONNECT kèm token (null = không kèm) rồi chờ khung trả lời đầu tiên: CONNECTED hoặc ERROR (null nếu quá hạn). */
    public Frame connect(String token) throws Exception {
        return connect(token, "0,0");
    }

    /** Như connect(token) nhưng khai nhịp tim: "10000,10000" = gửi và muốn nhận mỗi 10 giây. */
    public Frame connect(String token, String heartBeat) throws Exception {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("accept-version", "1.2");
        headers.put("heart-beat", heartBeat);
        if (token != null) {
            headers.put("Authorization", token.startsWith("Bearer ") ? token : "Bearer " + token);
        }
        send("CONNECT", headers, null);
        return nextFrame(Duration.ofSeconds(5));
    }

    public void subscribe(String id, String destination) throws Exception {
        send("SUBSCRIBE", Map.of("id", id, "destination", destination), null);
    }

    public void sendTo(String destination, String jsonBody) throws Exception {
        send("SEND", Map.of("destination", destination, "content-type", "application/json"), jsonBody);
    }

    // ------------------------------------------------------------------ nhận

    /** Khung kế tiếp trong hàng chờ, hoặc null nếu quá {@code timeout} mà chưa có. */
    public Frame nextFrame(Duration timeout) throws InterruptedException {
        return frames.poll(timeout.toMillis(), TimeUnit.MILLISECONDS);
    }

    /** Chờ khung có lệnh {@code command} (bỏ qua các khung khác); null nếu quá hạn. */
    public Frame awaitFrame(String command, Duration timeout) throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (true) {
            long left = deadline - System.nanoTime();
            if (left <= 0) {
                return null;
            }
            Frame f = frames.poll(left, TimeUnit.NANOSECONDS);
            if (f == null) {
                return null;
            }
            if (command.equals(f.command())) {
                return f;
            }
        }
    }

    /** Kết nối có đang mở không. */
    public boolean isOpen() {
        return session.isOpen();
    }

    /** Chờ kết nối bị đóng, trả mã đóng (code, reason); null nếu quá hạn mà vẫn mở. */
    public CloseStatus awaitClose(Duration timeout) throws InterruptedException {
        return closedLatch.await(timeout.toMillis(), TimeUnit.MILLISECONDS) ? closeStatus : null;
    }

    @Override
    public void close() {
        try {
            if (session.isOpen()) {
                session.close();
            }
        } catch (Exception ignored) {
            // đóng lúc dọn dẹp, lỗi cũng không sao
        }
    }

    // ------------------------------------------------------------------ phân tích khung

    static Frame parse(String payload) {
        if (payload.isBlank()) {
            return null;                                            // nhịp tim: chỉ có ký tự xuống dòng
        }
        String text = payload.endsWith("\0") ? payload.substring(0, payload.length() - 1) : payload;
        int split = text.indexOf("\n\n");
        String head = split < 0 ? text : text.substring(0, split);
        String body = split < 0 ? "" : text.substring(split + 2);
        String[] lines = head.split("\n");
        Map<String, String> headers = new LinkedHashMap<>();
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            if (colon > 0) {
                headers.putIfAbsent(lines[i].substring(0, colon), lines[i].substring(colon + 1));
            }
        }
        return new Frame(lines[0].trim(), headers, body);
    }
}

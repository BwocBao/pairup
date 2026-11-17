package com.pairup.support;

import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * Một kết nối WebSocket đã đăng ký /user/queue/ai (sự kiện hội thoại) và /user/queue/errors (lỗi), có sẵn hàm gửi lượt nói và các hàm chờ sự kiện theo loại.
 * Khung nhận về chia vào hai hàng chờ riêng nên chờ "lỗi" không làm mất sự kiện hội thoại và ngược lại.
 */
public final class AiSocket {

    private final RawStomp ws;
    private final Deque<String> events = new ArrayDeque<>();
    private final Deque<String> errors = new ArrayDeque<>();

    public AiSocket(RawStomp ws) throws Exception {
        this.ws = ws;
        ws.subscribe("sub-ai", "/user/queue/ai");
        ws.subscribe("sub-err", "/user/queue/errors");
    }

    private boolean pump(Duration timeout) throws InterruptedException {
        RawStomp.Frame f = ws.nextFrame(timeout);
        if (f == null) {
            return false;
        }
        if ("MESSAGE".equals(f.command())) {
            String destination = f.header("destination");
            if (destination != null && destination.endsWith("/queue/errors")) {
                errors.add(f.body());
            } else if (destination != null && destination.endsWith("/queue/ai")) {
                events.add(f.body());
            }
        }
        return true;
    }

    /** Gửi một lượt nói đầy đủ qua /app/ai/say. */
    public void say(UUID sessionId, String text, Double sttConfidence, Double speakingSeconds, String clientTurnId) throws Exception {
        ws.sendTo("/app/ai/say", Json.of("sessionId", sessionId.toString(), "text", text, "sttConfidence", sttConfidence,
                "speakingSeconds", speakingSeconds, "clientTurnId", clientTurnId));
    }

    public void say(UUID sessionId, String text) throws Exception {
        say(sessionId, text, null, null, null);
    }

    /** Bấm "Ngắt" qua /app/ai/interrupt. */
    public void interrupt(UUID sessionId) throws Exception {
        ws.sendTo("/app/ai/interrupt", Json.of("sessionId", sessionId.toString()));
    }

    /** Xin gợi ý qua /app/ai/hint. */
    public void hint(UUID sessionId) throws Exception {
        ws.sendTo("/app/ai/hint", Json.of("sessionId", sessionId.toString()));
    }

    /** Gửi thẳng nội dung JSON thô tới một đích tùy ý (để thử dữ liệu sai ở ngắt và gợi ý). */
    public void sayRawTo(String destination, String json) throws Exception {
        ws.sendTo(destination, json);
    }

    /** Gửi thẳng nội dung JSON thô (để thử dữ liệu sai). */
    public void sayRaw(String json) throws Exception {
        ws.sendTo("/app/ai/say", json);
    }

    /** Chờ sự kiện loại {@code type} (ACK, REPLY_SENTENCE, REPLY_END, ERROR); trả JSON của nó, null nếu quá hạn. Sự kiện loại khác được giữ lại. */
    public String awaitEvent(String type, Duration timeout) throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (true) {
            for (Iterator<String> it = events.iterator(); it.hasNext(); ) {
                String e = it.next();
                if (type.equals(JsonPath.read(e, "$.type"))) {
                    it.remove();
                    return e;
                }
            }
            long left = deadline - System.nanoTime();
            if (left <= 0 || !pump(Duration.ofNanos(left))) {
                return null;
            }
        }
    }

    /** Chờ một lỗi ở /user/queue/errors; trả JSON của lỗi, null nếu quá hạn. */
    public String awaitError(Duration timeout) throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (true) {
            if (!errors.isEmpty()) {
                return errors.poll();
            }
            long left = deadline - System.nanoTime();
            if (left <= 0 || !pump(Duration.ofNanos(left))) {
                return null;
            }
        }
    }

    /** Đọc mọi thứ đến trong khoảng {@code quiet} rồi trả các sự kiện hội thoại đã nhận theo thứ tự đến. */
    public List<String> drainEvents(Duration quiet) throws InterruptedException {
        while (pump(quiet)) {
            // tiếp tục cho tới khi im lặng đủ lâu
        }
        List<String> out = new ArrayList<>(events);
        events.clear();
        return out;
    }

    /** Lỗi đã nhận mà chưa ai lấy (sau khi {@link #drainEvents} đã đọc hết). */
    public List<String> pendingErrors() {
        return new ArrayList<>(errors);
    }
}

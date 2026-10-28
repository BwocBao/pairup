package com.pairup.support;

import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;

/**
 * Một kết nối WebSocket đã đăng ký hai kênh /user/queue/dm (tin nhắn) và /user/queue/errors (lỗi), có sẵn các hàm chờ sự kiện theo loại.
 * Khung nhận về được chia vào hai hàng chờ riêng nên chờ "lỗi" không làm mất sự kiện "tin nhắn" và ngược lại.
 */
public final class DmSocket {

    private final RawStomp ws;
    private final Deque<String> events = new ArrayDeque<>();
    private final Deque<String> errors = new ArrayDeque<>();

    public DmSocket(RawStomp ws) {
        this.ws = ws;
    }

    public RawStomp raw() {
        return ws;
    }

    /** Đọc một khung từ server, chia vào đúng hàng chờ. Trả false nếu quá hạn mà chưa có khung nào. */
    private boolean pump(Duration timeout) throws InterruptedException {
        RawStomp.Frame f = ws.nextFrame(timeout);
        if (f == null) {
            return false;
        }
        if ("MESSAGE".equals(f.command())) {
            String destination = f.header("destination");
            if (destination != null && destination.endsWith("/queue/errors")) {
                errors.add(f.body());
            } else if (destination != null && destination.endsWith("/queue/dm")) {
                events.add(f.body());
            }
        }
        return true;
    }

    /** Gửi một tin qua /app/dm/send. */
    public void send(long conversationId, String clientMsgId, String content) throws Exception {
        ws.sendTo("/app/dm/send", Json.of("conversationId", conversationId, "clientMsgId", clientMsgId, "content", content));
    }

    /** Chờ sự kiện loại {@code type} (MESSAGE, ACK, READ); trả JSON của nó, null nếu quá hạn. Sự kiện loại khác được giữ lại. */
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

    /** Đọc mọi thứ đến trong khoảng {@code quiet} rồi trả các sự kiện tin nhắn đã nhận (để khẳng định "không nhận gì" hoặc đếm số tin). */
    public List<String> drainEvents(Duration quiet) throws InterruptedException {
        while (pump(quiet)) {
            // tiếp tục cho tới khi im lặng đủ lâu
        }
        List<String> out = new ArrayList<>(events);
        events.clear();
        return out;
    }

    /** Tương tự drainEvents nhưng cho hàng chờ lỗi. */
    public List<String> drainErrors(Duration quiet) throws InterruptedException {
        while (pump(quiet)) {
            // tiếp tục cho tới khi im lặng đủ lâu
        }
        List<String> out = new ArrayList<>(errors);
        errors.clear();
        return out;
    }
}

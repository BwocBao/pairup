package com.pairup.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.user.SimpUserRegistry;

/** Hàm dùng chung cho các test tin nhắn: mở cuộc trò chuyện, mở kết nối đã đăng ký kênh, chèn tin bằng SQL. */
public abstract class ChatTestBase extends IntegrationTest {

    protected static final Duration WAIT = Duration.ofSeconds(5);
    protected static final Duration QUIET = Duration.ofMillis(600);
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired protected SimpUserRegistry userRegistry;

    // ------------------------------------------------------------------ cuộc trò chuyện

    /** A mở cuộc trò chuyện với B (đường tạm), trả mã cuộc trò chuyện. */
    protected long openConv(Account a, Account b) {
        var r = api.post("/api/conversations", Json.of("userId", userId(b.email())), a.accessToken());
        assertThat(r.status()).as("mở cuộc trò chuyện: %s", r.body()).isIn(200, 201);
        return ((Number) r.at("$.id")).longValue();
    }

    // ------------------------------------------------------------------ WebSocket

    /** Số đăng ký hiện có của một người ở một kênh (cộng mọi thiết bị). */
    protected long subscriptionCount(long userId, String destination) {
        var user = userRegistry.getUser(String.valueOf(userId));
        if (user == null) {
            return 0;
        }
        return user.getSessions().stream().flatMap(s -> s.getSubscriptions().stream())
                .filter(sub -> destination.equals(sub.getDestination())).count();
    }

    /** Chờ cho tới khi người dùng có ÍT NHẤT {@code atLeast} đăng ký ở kênh này (dùng cho client bên ngoài như PairUpStompClient). */
    protected void awaitSubscribed(long userId, String destination, int atLeast) {
        await().atMost(WAIT).until(() -> subscriptionCount(userId, destination) >= atLeast);
    }

    /**
     * Kết nối, đăng ký /user/queue/dm và /user/queue/errors, rồi CHỜ server ghi nhận đủ hai đăng ký. Bắt buộc: SUBSCRIBE và SEND
     * có thể được xử lý song song, nên nếu gửi ngay mà đăng ký chưa kịp ghi thì tin trả về bị mất (không phải lỗi của server mà do test chạy đua).
     */
    protected DmSocket dmSocket(Account account) throws Exception {
        long userId = userId(account.email());
        long dmBefore = subscriptionCount(userId, "/user/queue/dm");
        long errBefore = subscriptionCount(userId, "/user/queue/errors");
        RawStomp ws = wsConnect(account.accessToken());
        int n = SEQ.incrementAndGet();
        ws.subscribe("dm-" + n, "/user/queue/dm");
        ws.subscribe("err-" + n, "/user/queue/errors");
        await().atMost(WAIT).until(() -> subscriptionCount(userId, "/user/queue/dm") == dmBefore + 1
                && subscriptionCount(userId, "/user/queue/errors") == errBefore + 1);
        return new DmSocket(ws);
    }

    // ------------------------------------------------------------------ dữ liệu bằng SQL

    /** Chèn thẳng một tin vào CSDL (không qua WebSocket) với giờ cách đây {@code minutesAgo} phút. Trả mã tin. */
    protected long insertMessage(long conversationId, long senderId, String content, int minutesAgo) {
        Long id = jdbc.queryForObject("insert into direct_message (conversation_id, sender_id, content, client_msg_id, created_at)"
                        + " values (?, ?, ?, ?, now() - (? * interval '1 minute')) returning id",
                Long.class, conversationId, senderId, content, "sql-" + SEQ.incrementAndGet(), minutesAgo);
        jdbc.update("update conversation set last_message_at = now() - (? * interval '1 minute') where id = ?"
                + " and (last_message_at is null or last_message_at < now() - (? * interval '1 minute'))",
                minutesAgo, conversationId, minutesAgo);
        return id;
    }

    /** Tạo nhanh một người dùng đã xác nhận email bằng SQL (không qua đăng ký, để khỏi tốn thời gian băm mật khẩu). Trả mã người dùng. */
    protected long insertUser(String email, String status, boolean verified) {
        return jdbc.queryForObject("insert into users (email, password_hash, display_name, level, email_verified, status)"
                + " values (?, 'x', ?, 'B1', ?, ?) returning id", Long.class, email, "Nguoi " + email, verified, status);
    }
}

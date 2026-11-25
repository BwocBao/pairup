package com.pairup.support;

import static org.awaitility.Awaitility.await;

import com.pairup.common.security.JwtService;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Lớp nền cho mọi test tích hợp. Mỗi test chạy trên server THẬT (cổng ngẫu nhiên) với PostgreSQL và Redis thật
 * trong Docker, gọi qua HTTP như app Android sẽ gọi.
 *
 * - Mọi lớp test dùng CÙNG cấu hình nên Spring chỉ khởi động server và container MỘT lần cho cả bộ test.
 * - Trước MỖI test: xóa sạch bảng users (kéo theo các bảng con nhờ CASCADE), xóa sạch Redis, xóa email đã chụp.
 *   Nhờ vậy các test độc lập nhau, chạy thứ tự nào cũng được, và bộ đếm giới hạn tần suất luôn bắt đầu từ 0.
 * - Email không gửi thật: CapturingEmailSender giữ lại để test đọc mã (pairup.mail.mode=test tắt hai cách gửi thật).
 * - pairup.cleanup.initial-delay dài để việc dọn định kỳ không tự chạy giữa test; AccountCleanupTest gọi tay.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "pairup.mail.mode=test",
                "pairup.storage.mode=test",
                "pairup.goal.dev-practice-enabled=true",
                "pairup.push.mode=test",
                "pairup.call.agora.app-id=0123456789abcdef0123456789abcdef",
                "pairup.call.agora.app-certificate=fedcba9876543210fedcba9876543210",
                "pairup.call.sweep-interval=PT1S",
                "pairup.call.sweep-initial-delay=PT1S",
                "pairup.match.sweep-interval=PT1S",
                "pairup.match.sweep-initial-delay=PT1S",
                "pairup.match.topic-relax-seconds=3",
                "pairup.match.queue-offline-grace=PT6S",
                "pairup.match.session-offline-grace=PT3S",
                "pairup.presence.offline-grace=PT2S",
                "pairup.match.allow-rematch=true",
                "pairup.cleanup.initial-delay=PT24H",
                "pairup.outbox.relay-initial-delay=PT24H",           // gửi bù không tự chạy giữa test; OutboxTest gọi tay relayDue()
                "pairup.outbox.relay-min-age=PT0S",
                "pairup.outbox.cleanup-initial-delay=PT24H",         // như trên: OutboxTest gọi tay purge()
                "pairup.ai.daily-session-limit=3",                   // hạn mức nhỏ để test chạm trần nhanh (mặc định thật là 20)
                "pairup.ai.sweep-initial-delay=PT24H",               // bộ quét buổi AI bỏ quên không tự chạy giữa test; AiSessionTest gọi tay abandonIdle()
                "pairup.messaging.retry.delays=PT0.05S,PT0.1S",      // thử lại nhanh để test lỗi tạm thời không chờ hàng giây (3 lần)
                "pairup.messaging.retry.interactive-delays=PT0.05S,PT0.1S",
                "pairup.notification.cleanup-initial-delay=PT24H",    // như trên: NotificationPushTest gọi tay purge()
                "pairup.match.queue-log-cleanup-initial-delay=PT24H"  // như trên: MatchQueueLogCleanupTest gọi tay purge()
        })
@Import({ContainersConfig.class, IntegrationTest.MailTestConfig.class})
public abstract class IntegrationTest {

    /** Mật khẩu hợp lệ dùng chung trong test (có chữ hoa, chữ thường, chữ số, đủ 8 ký tự). */
    protected static final String PASSWORD = "Abcd1234";
    protected static final String NEW_PASSWORD = "Newpass99";

    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false)
    static class MailTestConfig {
        @Bean
        CapturingEmailSender capturingEmailSender() {
            return new CapturingEmailSender();
        }

        /** Kho ảnh giả trong bộ nhớ thay cho Cloudinary (pairup.storage.mode=test tắt hai kho thật). */
        @Bean
        CapturingImageStorage capturingImageStorage() {
            return new CapturingImageStorage();
        }

        /** LLM giả điều khiển được (@Primary: thắng FakeLlmClient trong code chính), để test worker AI đếm lượt gọi và dựng lỗi. */
        @Bean
        @org.springframework.context.annotation.Primary
        ProgrammableLlmClient programmableLlmClient() {
            return new ProgrammableLlmClient();
        }

        /** ml-service giả điều khiển được (@Primary: thắng bộ gọi HTTP thật), để test chấm điểm báo cáo mà không cần chạy ml-service. */
        @Bean
        @org.springframework.context.annotation.Primary
        ProgrammableMlClient programmableMlClient() {
            return new ProgrammableMlClient();
        }

        /** Bộ gửi thông báo đẩy giả thay cho Firebase (pairup.push.mode=test tắt hai bộ gửi thật). */
        @Bean
        CapturingPushSender capturingPushSender() {
            return new CapturingPushSender();
        }
    }

    private static final AtomicInteger EMAIL_SEQ = new AtomicInteger();

    @Autowired protected Environment env;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected StringRedisTemplate redis;
    @Autowired protected CapturingEmailSender mail;
    @Autowired protected CapturingImageStorage images;
    @Autowired protected CapturingPushSender push;
    @Autowired protected com.pairup.realtime.service.WebSocketSessionRegistry wsRegistry;
    @Autowired protected com.pairup.presence.PresencePublisher presencePublisher;
    @Autowired protected org.springframework.messaging.simp.SimpMessagingTemplate messaging;
    @Autowired protected JwtService jwtService;
    @Autowired protected org.springframework.amqp.rabbit.core.RabbitAdmin rabbitAdmin;
    @Autowired @Qualifier("mailExecutor") protected Executor mailExecutor;
    @Autowired @Qualifier("pushExecutor") protected Executor pushExecutor;

    protected Api api;
    private final java.util.List<RawStomp> openSockets = new java.util.concurrent.CopyOnWriteArrayList<>();

    @BeforeEach
    void resetState() {
        api = new Api(Integer.parseInt(env.getRequiredProperty("local.server.port")));
        awaitMailIdle();                                  // email của test trước (nếu còn) gửi xong rồi mới xóa
        awaitPushIdle();                                  // thông báo đẩy của test trước (nếu còn) cũng vậy
        awaitBackgroundWorkIdle();                        // worker AI của test trước (nếu còn) làm xong, kẻo giữ khóa bảng làm TRUNCATE bị deadlock
        jdbc.execute("TRUNCATE TABLE users RESTART IDENTITY CASCADE");
        jdbc.execute("TRUNCATE TABLE ai_call_log RESTART IDENTITY");          // không có khóa ngoại tới users nên CASCADE ở trên không dọn tới
        presencePublisher.reset();                        // lịch "báo offline" của test trước không được rơi vào test này (mã người dùng được dùng lại)
        flushRedis();
        mail.clear();
        images.clear();
        push.clear();
    }

    /**
     * Sau mỗi test: đóng mọi kết nối WebSocket test đã mở và CHỜ sổ kết nối của server sạch hẳn. Bắt buộc, vì id người dùng
     * được dùng lại giữa các test (TRUNCATE ... RESTART IDENTITY), kết nối sót lại của test trước sẽ tính vào giới hạn của test sau.
     */
    @AfterEach
    void closeWebSockets() {
        openSockets.forEach(RawStomp::close);
        openSockets.clear();
        await().atMost(Duration.ofSeconds(10)).until(() -> wsRegistry.size() == 0);
    }

    // ------------------------------------------------------------------ WebSocket

    protected int port() {
        return Integer.parseInt(env.getRequiredProperty("local.server.port"));
    }

    /** Mở một kết nối WebSocket (chỉ bắt tay), tự đóng sau test. */
    protected RawStomp wsOpen() throws Exception {
        RawStomp s = RawStomp.open(port());
        openSockets.add(s);
        return s;
    }

    /** Mở kết nối rồi CONNECT bằng token, khẳng định server trả CONNECTED. */
    protected RawStomp wsConnect(String accessToken) throws Exception {
        RawStomp s = wsOpen();
        RawStomp.Frame reply = s.connect(accessToken);
        if (reply == null || !"CONNECTED".equals(reply.command())) {
            throw new IllegalStateException("CONNECT không thành công: " + reply);
        }
        return s;
    }

    // ------------------------------------------------------------------ Redis / CSDL

    protected void flushRedis() {
        redis.execute((org.springframework.data.redis.core.RedisCallback<Object>) c -> {
            c.serverCommands().flushAll();
            return null;
        });
    }

    /** Xóa các khóa giới hạn tần suất khớp mẫu (ví dụ "rl:login:*"), để một test chạm ngưỡng nhiều lần. */
    protected void clearRateLimit(String pattern) {
        var keys = redis.keys(pattern);
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
    }

    /** Bỏ thời gian giãn cách 60 giây giữa hai lần xin mã, để test không phải ngủ chờ. */
    protected void skipCodeCooldown() {
        clearRateLimit("rl:code-cooldown:*");
    }

    protected int countUsers(String email) {
        return jdbc.queryForObject("select count(*) from users where email = ?", Integer.class, email);
    }

    protected long userId(String email) {
        return jdbc.queryForObject("select id from users where email = ?", Long.class, email);
    }

    // ------------------------------------------------------------------ Email

    protected void awaitMailIdle() {
        ThreadPoolExecutor pool = ((ThreadPoolTaskExecutor) mailExecutor).getThreadPoolExecutor();
        await().atMost(Duration.ofSeconds(10))
                .until(() -> pool.getQueue().isEmpty() && pool.getActiveCount() == 0);
    }

    /**
     * Chờ các worker nền (hàng đợi ai.chat, ai.correction, ai.feedback) làm xong việc của test trước: hàng đợi trống VÀ CSDL không còn câu lệnh nào đang chạy ngoài
     * kết nối này. Không chờ thì một worker đang ghi (giữ khóa dòng) gặp lệnh TRUNCATE ... CASCADE của test sau có thể gây deadlock.
     * Quá hạn thì thôi, không làm hỏng test (việc nền có thể đang bị chính test đó cố ý giữ).
     */
    protected void awaitBackgroundWorkIdle() {
        try {
            await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(50)).until(() -> {
                for (String queue : java.util.List.of(com.pairup.messaging.Queues.AI_CHAT, com.pairup.messaging.Queues.AI_CORRECTION, com.pairup.messaging.Queues.AI_FEEDBACK)) {
                    if (rabbitAdmin.getQueueInfo(queue).getMessageCount() > 0) {
                        return false;
                    }
                }
                Integer busy = jdbc.queryForObject("select count(*) from pg_stat_activity where datname = current_database() "
                        + "and pid <> pg_backend_pid() and backend_type = 'client backend' and state <> 'idle'", Integer.class);
                return busy != null && busy == 0;
            });
        } catch (org.awaitility.core.ConditionTimeoutException e) {
            // đi tiếp
        }
    }

    /** Chờ bể luồng gửi thông báo đẩy rảnh (mọi thông báo đã được giao cho bộ gửi giả). */
    protected void awaitPushIdle() {
        ThreadPoolExecutor pool = ((ThreadPoolTaskExecutor) pushExecutor).getThreadPoolExecutor();
        await().atMost(Duration.ofSeconds(10))
                .until(() -> pool.getQueue().isEmpty() && pool.getActiveCount() == 0);
    }

    /** Chờ email gửi tới {@code email} có thêm ít nhất 1 cái so với {@code before} rồi trả mã 6 số của email mới nhất. */
    protected String awaitCode(String email, int before) {
        await().atMost(Duration.ofSeconds(10)).until(() -> mail.count(email) > before);
        var mails = mail.to(email);
        return mails.get(mails.size() - 1).code();
    }

    /** Mã của email đầu tiên gửi tới địa chỉ này. */
    protected String awaitCode(String email) {
        return awaitCode(email, 0);
    }

    /** Khẳng định KHÔNG có email mới nào tới {@code email} (đợi bể luồng gửi mail rảnh rồi mới đếm). */
    protected boolean noNewMail(String email, int before) {
        awaitMailIdle();
        return mail.count(email) == before;
    }

    /** Một mã 6 số chắc chắn khác {@code code}. */
    protected static String wrongCodeFor(String code) {
        return "000000".equals(code) ? "111111" : "000000";
    }

    // ------------------------------------------------------------------ Tài khoản

    protected static String newEmail() {
        return "u" + EMAIL_SEQ.incrementAndGet() + "-" + UUID.randomUUID().toString().substring(0, 8) + "@test.com";
    }

    /** Thông tin một người dùng đã đăng nhập: email, mật khẩu và hai token của một thiết bị. */
    public record Account(String email, String password, String accessToken, String refreshToken) {
        public UUID familyId(JwtService jwt) {
            return jwt.parse(accessToken).orElseThrow().familyId();
        }
    }

    protected Api.Resp register(String email, String password) {
        return api.post("/api/auth/register", Json.of(
                "email", email, "password", password, "displayName", "Ten Test",
                "level", "B1", "goals", java.util.List.of("TRAVEL"), "dailyGoalMinutes", 10));
    }

    protected Api.Resp verifyEmail(String email, String code, String deviceName) {
        return api.post("/api/auth/verify-email", Json.of("email", email, "code", code, "deviceName", deviceName));
    }

    protected Api.Resp loginRaw(String email, String password, String deviceName) {
        return api.post("/api/auth/login", Json.of("email", email, "password", password, "deviceName", deviceName));
    }

    /** Đăng ký + nhập mã xác nhận (đăng nhập luôn). Trả tài khoản với token của phiên xác nhận. */
    protected Account newVerifiedAccount() {
        String email = newEmail();
        var reg = register(email, PASSWORD);
        if (reg.status() != 201) {
            throw new IllegalStateException("Đăng ký lỗi " + reg.status() + ": " + reg.body());
        }
        var ver = verifyEmail(email, awaitCode(email), "Xac nhan");
        if (ver.status() != 200) {
            throw new IllegalStateException("Xác nhận email lỗi " + ver.status() + ": " + ver.body());
        }
        return new Account(email, PASSWORD, ver.at("$.accessToken"), ver.at("$.refreshToken"));
    }

    /** Đăng nhập thêm một thiết bị (phải thành công). */
    protected Account login(Account a, String deviceName) {
        var r = loginRaw(a.email(), a.password(), deviceName);
        if (r.status() != 200) {
            throw new IllegalStateException("Đăng nhập lỗi " + r.status() + ": " + r.body());
        }
        return new Account(a.email(), a.password(), r.at("$.accessToken"), r.at("$.refreshToken"));
    }

    /** SHA-256 dạng hex, giống cách server băm refresh token / resetToken (để test tìm dòng trong CSDL). */
    protected static String sha256(String raw) {
        try {
            var md = java.security.MessageDigest.getInstance("SHA-256");
            return java.util.HexFormat.of().formatHex(md.digest(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    protected Api.Resp me(String accessToken) {
        return api.get("/api/users/me", accessToken);
    }

    protected Api.Resp refresh(String refreshToken) {
        return api.post("/api/auth/refresh", Json.of("refreshToken", refreshToken));
    }
}

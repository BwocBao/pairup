package com.pairup.common.log;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.pairup.support.ChatTestBase;
import com.pairup.support.Json;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.event.KeyValuePair;

/**
 * Log của backend: mã yêu cầu (requestId) trả về và gắn vào mọi dòng log, nhật ký truy cập mỗi yêu cầu một dòng, và các sự kiện nghiệp vụ
 * (đăng nhập, kết bạn, cuộc gọi). Test gắn một bộ thu vào hai logger "pairup.access" và "pairup.event" rồi gọi API THẬT qua HTTP.
 * Điều quan trọng nhất cần giữ: log KHÔNG chứa mật khẩu, query string, email đầy đủ.
 */
class RequestLogTest extends ChatTestBase {

    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
    private final List<Logger> attached = new ArrayList<>();

    @BeforeEach
    void attach() {
        appender.start();
        for (String name : List.of("pairup.access", "pairup.event")) {
            Logger logger = (Logger) LoggerFactory.getLogger(name);
            logger.addAppender(appender);
            attached.add(logger);
        }
    }

    @AfterEach
    void detach() {
        attached.forEach(l -> l.detachAppender(appender));
        appender.stop();
    }

    // ------------------------------------------------------------------ hàm hỗ trợ

    private List<ILoggingEvent> events() {
        synchronized (appender) {
            return new ArrayList<>(appender.list);
        }
    }

    private static Map<String, Object> fields(ILoggingEvent e) {
        Map<String, Object> m = new java.util.HashMap<>();
        if (e.getKeyValuePairs() != null) {
            for (KeyValuePair kv : e.getKeyValuePairs()) {
                m.put(kv.key, kv.value);
            }
        }
        return m;
    }

    /** Các sự kiện nghiệp vụ (logger pairup.event) có tên {@code name}. */
    private List<ILoggingEvent> named(String name) {
        return events().stream().filter(e -> name.equals(fields(e).get("event"))).toList();
    }

    private void awaitEvent(String name) {
        await().atMost(Duration.ofSeconds(5)).until(() -> !named(name).isEmpty());
    }

    /** Toàn bộ chữ của mọi dòng đã thu (câu chữ + các trường), để khẳng định điều KHÔNG được xuất hiện. */
    private String everything() {
        StringBuilder sb = new StringBuilder();
        for (ILoggingEvent e : events()) {
            sb.append(e.getFormattedMessage()).append(' ').append(fields(e)).append(' ').append(e.getMDCPropertyMap()).append('\n');
        }
        return sb.toString();
    }

    private ILoggingEvent accessLine(String method, String path) {
        return events().stream()
                .filter(e -> "http.request".equals(fields(e).get("event")) && method.equals(fields(e).get("method")) && path.equals(fields(e).get("path")))
                .findFirst().orElseThrow(() -> new AssertionError("Không có dòng truy cập " + method + " " + path + " trong: " + everything()));
    }

    // ------------------------------------------------------------------ mã yêu cầu

    @Test
    @DisplayName("Mỗi phản hồi có X-Request-Id; mã hợp lệ từ client được giữ, mã sai bị thay bằng mã mới")
    void requestIdHeader() {
        var plain = api.get("/api/users/me");
        assertThat(plain.header("X-Request-Id")).matches("[0-9a-f]{32}");

        var echoed = api.send("GET", "/api/users/me", null, null, Map.of("X-Request-Id", "nginx-abc12345.xyz"));
        assertThat(echoed.header("X-Request-Id")).isEqualTo("nginx-abc12345.xyz");

        // Mã có khoảng trắng hoặc quá ngắn: không tin, tự sinh mã mới (chống chèn dòng log giả qua header)
        for (String bad : List.of("has spaces in it", "short", "x".repeat(65), "bad;id=1234567")) {
            var r = api.send("GET", "/api/users/me", null, null, Map.of("X-Request-Id", bad));
            assertThat(r.header("X-Request-Id")).as("mã sai %s", bad).matches("[0-9a-f]{32}");
        }
    }

    @Test
    @DisplayName("Dòng truy cập mang đúng requestId, mã trạng thái, mã lỗi; userId xuất hiện khi đã đăng nhập")
    void accessLineCarriesRequestIdStatusAndUser() {
        var wrong = api.post("/api/auth/login", Json.of("email", "khong-co@example.com", "password", "Sai12345"));
        assertThat(wrong.status()).isEqualTo(401);
        ILoggingEvent line = accessLine("POST", "/api/auth/login");
        assertThat(fields(line)).containsEntry("status", 401).containsEntry("errorCode", "INVALID_CREDENTIALS");
        assertThat(fields(line).get("durationMs")).isInstanceOf(Number.class);
        assertThat(line.getMDCPropertyMap()).containsEntry("requestId", wrong.header("X-Request-Id"));
        assertThat(line.getMDCPropertyMap()).doesNotContainKey("userId");     // chưa đăng nhập

        Account a = newVerifiedAccount();
        var me = me(a.accessToken());
        assertThat(me.status()).isEqualTo(200);
        ILoggingEvent meLine = events().stream()
                .filter(e -> me.header("X-Request-Id").equals(e.getMDCPropertyMap().get("requestId")) && "http.request".equals(fields(e).get("event")))
                .findFirst().orElseThrow();
        assertThat(meLine.getMDCPropertyMap()).containsEntry("userId", String.valueOf(userId(a.email())));
        assertThat(meLine.getLevel().toString()).isEqualTo("INFO");
    }

    @Test
    @DisplayName("Log không chứa mật khẩu, query string; /actuator không bị ghi")
    void logsNeverContainSecretsOrQuery() {
        api.post("/api/auth/login?token=BI-MAT-QUERY", Json.of("email", "an@example.com", "password", "MatKhauRat-Bi-Mat9"));
        api.get("/actuator/health");
        ILoggingEvent line = accessLine("POST", "/api/auth/login");
        assertThat(fields(line).get("path")).isEqualTo("/api/auth/login");
        String all = everything();
        assertThat(all).doesNotContain("BI-MAT-QUERY").doesNotContain("MatKhauRat-Bi-Mat9").doesNotContain("an@example.com");
        assertThat(events().stream().noneMatch(e -> String.valueOf(fields(e).get("path")).startsWith("/actuator"))).isTrue();
    }

    // ------------------------------------------------------------------ sự kiện đăng nhập

    @Test
    @DisplayName("Đăng nhập: sai ghi auth.login.failed (email đã che), đúng ghi auth.login.success kèm userId")
    void loginEvents() {
        Account a = newVerifiedAccount();
        int before = named("auth.login.failed").size();
        assertThat(loginRaw(a.email(), "SaiMatKhau99", "may-test").status()).isEqualTo(401);
        var failed = named("auth.login.failed");
        assertThat(failed).hasSize(before + 1);
        ILoggingEvent f = failed.get(failed.size() - 1);
        assertThat(fields(f)).containsEntry("reason", "wrong_password");
        assertThat(String.valueOf(fields(f).get("email"))).contains("***").isNotEqualTo(a.email());
        assertThat(everything()).doesNotContain(a.email()).doesNotContain("SaiMatKhau99");

        assertThat(loginRaw(a.email(), a.password(), "may-test").status()).isEqualTo(200);
        ILoggingEvent ok = named("auth.login.success").get(named("auth.login.success").size() - 1);
        assertThat(fields(ok)).containsEntry("userId", userId(a.email())).containsEntry("device", "may-test");

        assertThat(loginRaw("khong-ton-tai@example.com", "Abcd1234", "x").status()).isEqualTo(401);
        assertThat(named("auth.login.failed").stream().map(e -> fields(e).get("reason"))).contains("unknown_email");
    }

    @Test
    @DisplayName("Vượt giới hạn tần suất: ghi ratelimit.exceeded, KHÔNG ghi email hay IP của người dùng")
    void rateLimitEvent() {
        String email = newEmail();
        for (int i = 0; i < 12; i++) {   // ngưỡng đăng nhập theo email là 10 lần / 15 phút
            loginRaw(email, "Abcd1234", "x");
        }
        var limited = named("ratelimit.exceeded");
        assertThat(limited).isNotEmpty();
        assertThat(fields(limited.get(0)).get("rule").toString()).startsWith("rl:login");
        assertThat(everything()).doesNotContain(email);
    }

    // ------------------------------------------------------------------ kết bạn và cuộc gọi

    @Test
    @DisplayName("Kết bạn và cuộc gọi: mỗi bước ghi một sự kiện kèm mã người và mã cuộc gọi")
    void friendAndCallEvents() {
        Account a = newVerifiedAccount();
        Account b = newVerifiedAccount();
        long conv = openConv(a, b);
        long aId = userId(a.email());
        long bId = userId(b.email());

        assertThat(api.post("/api/conversations/" + conv + "/friend-request", null, a.accessToken()).status()).isEqualTo(200);
        awaitEvent("friend.requested");
        assertThat(fields(named("friend.requested").get(0))).containsEntry("fromUserId", aId).containsEntry("toUserId", bId);

        assertThat(api.post("/api/conversations/" + conv + "/friend-request/accept", null, b.accessToken()).status()).isEqualTo(200);
        awaitEvent("friend.accepted");
        assertThat(fields(named("friend.accepted").get(0))).containsEntry("byUserId", bId);

        var started = api.post("/api/conversations/" + conv + "/call", null, a.accessToken());
        assertThat(started.status()).isEqualTo(201);
        String callId = started.at("$.callId");
        awaitEvent("call.started");
        assertThat(fields(named("call.started").get(0))).containsEntry("callId", callId).containsEntry("callerId", aId).containsEntry("calleeId", bId);

        assertThat(api.post("/api/calls/" + callId + "/accept", null, b.accessToken()).status()).isEqualTo(200);
        awaitEvent("call.accepted");
        assertThat(fields(named("call.accepted").get(0))).containsEntry("callId", callId);

        assertThat(api.post("/api/calls/" + callId + "/end", null, a.accessToken()).status()).isEqualTo(200);
        awaitEvent("call.ended");
        assertThat(fields(named("call.ended").get(0))).containsEntry("callId", callId);

        // Dòng sự kiện mang requestId của chính yêu cầu "kết thúc" (log chạy sau commit nhưng vẫn trên luồng của yêu cầu)
        assertThat(named("call.ended").get(0).getMDCPropertyMap()).containsKey("requestId");

        assertThat(api.delete("/api/conversations/" + conv + "/friend", a.accessToken()).status()).isEqualTo(200);
        awaitEvent("friend.removed");
        assertThat(fields(named("friend.removed").get(0))).containsEntry("byUserId", aId).containsEntry("otherUserId", bId);

        // Log cuộc gọi không chứa token vào phòng Agora
        assertThat(everything()).doesNotContain(a.accessToken()).doesNotContain(a.refreshToken());
    }

    @Test
    @DisplayName("Làm sạch giá trị: xuống dòng và ký tự điều khiển không chèn được dòng log giả")
    void eventValuesAreSanitized() {
        EventLog.info("test.sanitize", "device", "may\nINJECT event=auth.login.success\tx", "n", 5);
        ILoggingEvent e = named("test.sanitize").get(0);
        assertThat(e.getFormattedMessage()).doesNotContain("\n").contains("device=may INJECT");
        assertThat(String.valueOf(fields(e).get("device"))).doesNotContain("\n").doesNotContain("\t");
    }
}

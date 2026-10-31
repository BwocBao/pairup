package com.pairup.report;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.Api;
import com.pairup.support.ChatTestBase;
import com.pairup.support.Json;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Báo cáo người dùng: POST /api/reports, theo buổi ghép cặp hoặc theo cuộc trò chuyện. */
class ReportTest extends ChatTestBase {

    private Api.Resp report(Account who, Object... keyValues) {
        return api.post("/api/reports", Json.of(keyValues), who.accessToken());
    }

    private int reportRows() {
        return jdbc.queryForObject("select count(*) from report", Integer.class);
    }

    /** Hai người được ghép thành một buổi đang diễn ra. Trả mã buổi. */
    private String pairUp(Account a, Account b) throws Exception {
        wsConnect(a.accessToken());
        wsConnect(b.accessToken());
        assertThat(api.post("/api/match/join", null, a.accessToken()).<String>at("$.status")).isEqualTo("WAITING");
        var r = api.post("/api/match/join", null, b.accessToken());
        assertThat(r.<String>at("$.status")).isEqualTo("MATCHED");
        return r.at("$.session.sessionId");
    }

    @Test
    @DisplayName("Báo cáo theo cuộc trò chuyện: 201 PENDING, người bị báo cáo là NGƯỜI KIA, mô tả được cắt khoảng trắng, chưa có điểm AI")
    void reportConversation() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);

        var r = report(a, "conversationId", conv, "reason", "HARASSMENT", "description", "  Nhắn tin làm phiền liên tục  ");

        assertThat(r.status()).isEqualTo(201);
        assertThat(r.<String>at("$.status")).isEqualTo("PENDING");
        var row = jdbc.queryForMap("select * from report where id = ?", ((Number) r.at("$.id")).longValue());
        assertThat(((Number) row.get("reporter_id")).longValue()).isEqualTo(userId(a.email()));
        assertThat(((Number) row.get("reported_id")).longValue()).isEqualTo(userId(b.email()));
        assertThat(((Number) row.get("conversation_id")).longValue()).isEqualTo(conv);
        assertThat(row.get("call_session_id")).isNull();
        assertThat(row.get("reason")).isEqualTo("HARASSMENT");
        assertThat(row.get("description")).isEqualTo("Nhắn tin làm phiền liên tục");
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(row.get("ai_status")).isEqualTo("NONE");
    }

    @Test
    @DisplayName("Báo cáo theo buổi ghép cặp (đang diễn ra): gắn vào phòng gọi của buổi, người bị báo cáo là người kia, báo cáo không tự chặn và không thông báo cho họ")
    void reportSession() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        String s = pairUp(a, b);

        var r = report(b, "sessionId", s, "reason", "INSULT");

        assertThat(r.status()).isEqualTo(201);
        var row = jdbc.queryForMap("select * from report");
        assertThat(((Number) row.get("reporter_id")).longValue()).isEqualTo(userId(b.email()));
        assertThat(((Number) row.get("reported_id")).longValue()).isEqualTo(userId(a.email()));
        assertThat(row.get("conversation_id")).isNull();
        assertThat(row.get("description")).isNull();
        assertThat(jdbc.queryForObject("select match_session_id::text from call_session where id = ?", String.class, row.get("call_session_id")))
                .isEqualTo(s);
        assertThat(jdbc.queryForObject("select count(*) from blocked_user", Integer.class)).as("không tự chặn").isZero();
        assertThat(jdbc.queryForObject("select count(*) from notification", Integer.class)).as("không thông báo cho ai").isZero();
        assertThat(api.get("/api/match/current", a.accessToken()).<String>at("$.status")).as("buổi không bị ảnh hưởng").isEqualTo("MATCHED");
    }

    @Test
    @DisplayName("Mỗi người báo cáo một cuộc trò chuyện / một buổi một lần: lặp lại 409 ALREADY_REPORTED và không tạo thêm; người kia vẫn báo cáo được")
    void oneReportPerTarget() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        assertThat(report(a, "conversationId", conv, "reason", "SPAM").status()).isEqualTo(201);

        var again = report(a, "conversationId", conv, "reason", "OTHER");
        assertThat(again.status()).isEqualTo(409);
        assertThat(again.code()).isEqualTo("ALREADY_REPORTED");
        assertThat(reportRows()).isEqualTo(1);
        assertThat(report(b, "conversationId", conv, "reason", "SPAM").status()).as("người kia báo cáo lại").isEqualTo(201);
        assertThat(reportRows()).isEqualTo(2);

        var c = newVerifiedAccount();
        var d = newVerifiedAccount();
        String s = pairUp(c, d);
        assertThat(report(c, "sessionId", s, "reason", "SPAM").status()).isEqualTo(201);
        assertThat(report(c, "sessionId", s, "reason", "SPAM").code()).isEqualTo("ALREADY_REPORTED");
        assertThat(reportRows()).isEqualTo(3);
    }

    @Test
    @DisplayName("Hai máy cùng bấm báo cáo một lúc: đúng một báo cáo được tạo (201), máy kia nhận 409")
    void simultaneousReports() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            CountDownLatch go = new CountDownLatch(1);
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                futures.add(pool.submit(() -> {
                    go.await();
                    return report(a, "conversationId", conv, "reason", "SPAM").status();
                }));
            }
            go.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> f : futures) {
                statuses.add(f.get());
            }
            assertThat(statuses.stream().filter(x -> x == 201).count()).as("%s", statuses).isEqualTo(1);
            assertThat(statuses.stream().filter(x -> x == 409).count()).isEqualTo(3);
        } finally {
            pool.shutdownNow();
        }
        assertThat(reportRows()).isEqualTo(1);
    }

    @Test
    @DisplayName("Dữ liệu sai bị từ chối 400 và không ghi gì: gửi cả hai hoặc không gửi mã nào, lý do lạ hoặc thiếu, mô tả quá 500 ký tự")
    void validation() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);

        assertThat(report(a, "reason", "SPAM").status()).as("không có đích").isEqualTo(400);
        assertThat(report(a, "conversationId", conv, "sessionId", UUID.randomUUID().toString(), "reason", "SPAM").status()).as("cả hai đích").isEqualTo(400);
        assertThat(report(a, "conversationId", conv, "reason", "RUDE").status()).as("lý do lạ").isEqualTo(400);
        assertThat(report(a, "conversationId", conv).status()).as("thiếu lý do").isEqualTo(400);
        var tooLong = report(a, "conversationId", conv, "reason", "OTHER", "description", "x".repeat(501));
        assertThat(tooLong.status()).isEqualTo(400);
        assertThat(tooLong.code()).isEqualTo("VALIDATION_ERROR");
        assertThat(reportRows()).isZero();

        var blank = report(a, "conversationId", conv, "reason", "OTHER", "description", "x".repeat(500));
        assertThat(blank.status()).as("đúng 500 ký tự vẫn được").isEqualTo(201);
    }

    @Test
    @DisplayName("Mô tả toàn khoảng trắng được coi như không có mô tả")
    void blankDescriptionIsNull() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);

        assertThat(report(a, "conversationId", conv, "reason", "OTHER", "description", "   ").status()).isEqualTo(201);

        assertThat(jdbc.queryForObject("select description from report", String.class)).isNull();
    }

    @Test
    @DisplayName("Người ngoài cuộc trò chuyện / buổi, hoặc mã không tồn tại: 404 (không lộ có tồn tại); chưa đăng nhập: 401")
    void accessControl() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var x = newVerifiedAccount();
        long conv = openConv(a, b);
        String s = pairUp(a, b);

        var onConv = report(x, "conversationId", conv, "reason", "SPAM");
        assertThat(onConv.status()).isEqualTo(404);
        assertThat(onConv.code()).isEqualTo("NOT_FOUND");
        var onSession = report(x, "sessionId", s, "reason", "SPAM");
        assertThat(onSession.status()).isEqualTo(404);
        assertThat(onSession.code()).isEqualTo("SESSION_NOT_FOUND");
        assertThat(report(a, "conversationId", 999_999L, "reason", "SPAM").status()).isEqualTo(404);
        assertThat(report(a, "sessionId", UUID.randomUUID().toString(), "reason", "SPAM").status()).isEqualTo(404);
        assertThat(api.post("/api/reports", Json.of("conversationId", conv, "reason", "SPAM")).status()).isEqualTo(401);
        assertThat(reportRows()).isZero();
    }

    @Test
    @DisplayName("Giới hạn: tối đa 10 báo cáo mỗi giờ, báo cáo thứ 11 bị 429")
    void rateLimit() {
        var a = newVerifiedAccount();
        List<Integer> statuses = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            long other = insertUser("bao-cao-" + i + "@test.com", "ACTIVE", true);
            long me = userId(a.email());
            jdbc.update("insert into conversation (user_a_id, user_b_id, pair_key) values (?, ?, ?)",
                    Math.min(me, other), Math.max(me, other), Math.min(me, other) + ":" + Math.max(me, other));
            long conv = jdbc.queryForObject("select max(id) from conversation", Long.class);
            statuses.add(report(a, "conversationId", conv, "reason", "SPAM").status());
        }

        assertThat(statuses.subList(0, 10)).containsOnly(201);
        assertThat(statuses.get(10)).isEqualTo(429);
        assertThat(reportRows()).isEqualTo(10);
    }
}

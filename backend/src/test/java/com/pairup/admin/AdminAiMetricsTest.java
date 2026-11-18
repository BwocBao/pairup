package com.pairup.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.pairup.ai.service.AiQuota;
import com.pairup.support.AdminTestBase;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

/** Theo dõi gia sư AI cho admin ({@code GET /api/admin/metrics/ai}): số liệu tính từ ai_session, ai_turn, ai_feedback và bộ đếm Redis. */
class AdminAiMetricsTest extends AdminTestBase {

    @Autowired AiQuota quota;
    @Value("${pairup.ai.llm.gemini.daily-budget:450}") int dailyBudget;

    private String scenario() {
        return jdbc.queryForObject("select id from scenario where level = 'B1' and active order by id limit 1", String.class);
    }

    /** Vừa xảy ra (5 giây trước: vẫn là "hôm nay" trừ khi chạy đúng nửa đêm), hôm qua (30 giờ trước, không bao giờ là hôm nay) và cách đây 10 ngày. */
    private static final long RECENT = 0;
    private static final long YESTERDAY = 30;
    private static final long LONG_AGO = 240;

    private static Instant when(long hoursAgo) {
        return hoursAgo == RECENT ? Instant.now().minusSeconds(5) : ago(hoursAgo);
    }

    private UUID session(Account user, String status, int turnCount, UUID resumedFrom, long hoursAgo) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into ai_session (id, user_id, scenario_id, scenario_level, user_level_at_start, counts_for_level, mode, correction_mode, status, started_at, turn_count, resumed_from_id)"
                + " values (?, ?, ?, 'B1', 'B1', true, 'TURN', 'END', ?, ?, ?, ?)", id, userId(user.email()), scenario(), status, Timestamp.from(when(hoursAgo)), turnCount, resumedFrom);
        return id;
    }

    private void turn(UUID session, int index, String replyStatus, String correctionStatus, String provider, String model, Integer ttft, Integer latency, Integer tokensIn,
                      Integer tokensOut, String version, long hoursAgo) {
        jdbc.update("insert into ai_turn (session_id, turn_index, learner_text, ai_reply, reply_status, correction_status, provider, model_name, ttft_ms, latency_ms, tokens_in, tokens_out, prompt_version, created_at)"
                + " values (?, ?, 'hello there', 'hi', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", session, index, replyStatus, correctionStatus, provider, model, ttft, latency, tokensIn, tokensOut, version,
                Timestamp.from(when(hoursAgo)));
    }

    private void callLog(String kind, String outcome, Integer latency, long hoursAgo) {
        jdbc.update("insert into ai_call_log (kind, outcome, provider, model_name, prompt_version, latency_ms, created_at) values (?, ?, 'FREE_API', 'model-a', ?, ?, ?)",
                kind, outcome, kind.equals("HINT") ? "hint.v1" : "memory.v1", latency, Timestamp.from(when(hoursAgo)));
    }

    private void feedback(UUID session, String status, long hoursAgo) {
        jdbc.update("insert into ai_feedback (session_id, status, score_version, created_at) values (?, ?, 'v1', ?)", session, status, Timestamp.from(when(hoursAgo)));
    }

    /**
     * Bộ dữ liệu mẫu (tất cả vừa xảy ra, trừ buổi s5 cách đây 10 ngày): u1 có s1 (4 lượt), s2 (2 lượt), s6 (0 lượt, ENDED) = 3 buổi hôm nay (đủ hạn mức thử 3 buổi); u2 có s3 (đang chạy, bắt đầu HÔM QUA) và s4 (tự đóng, hôm nay,
     * tiếp tục s1); u3 chỉ có s5 cũ. Năm lời đáp thành công có độ trễ 1000..5000 ms và TTFT 500..900 ms.
     */
    private void seed() {
        Account u1 = newVerifiedAccount();
        Account u2 = newVerifiedAccount();
        Account u3 = newVerifiedAccount();
        UUID s1 = session(u1, "ENDED", 4, null, RECENT);
        UUID s2 = session(u1, "ENDED", 2, null, RECENT);
        session(u2, "ACTIVE", 0, null, YESTERDAY);
        UUID s4 = session(u2, "ABANDONED", 6, s1, RECENT);
        UUID s5 = session(u3, "ENDED", 10, null, LONG_AGO);
        session(u1, "ENDED", 0, null, RECENT);
        turn(s1, 0, "DONE", "DONE", "FREE_API", "model-a", 500, 1000, 100, 20, "tutor.v1", RECENT);
        turn(s1, 1, "DONE", "DONE", "FREE_API", "model-a", 600, 2000, 100, 20, "tutor.v1", RECENT);
        turn(s1, 2, "DONE", "DONE", "FREE_API", "model-a", 700, 3000, 100, 20, "tutor.v1", RECENT);
        turn(s1, 3, "DONE", "FAILED", "FREE_API", "model-a", 800, 4000, 100, 20, "tutor.v1", RECENT);
        turn(s2, 0, "DONE", "DONE", "FREE_API", "model-b", 900, 5000, 100, 20, "tutor.v2", RECENT);
        turn(s2, 1, "FAILED", "DONE", null, null, null, null, null, null, null, RECENT);
        turn(s4, 0, "CANCELLED", "DONE", null, null, null, null, null, null, null, RECENT);
        turn(s4, 1, "CANCELLED", "PENDING", null, null, null, null, null, null, null, RECENT);
        turn(s4, 2, "PENDING", "PENDING", null, null, null, null, null, null, null, RECENT);
        turn(s5, 0, "DONE", "DONE", "FREE_API", "model-old", 99999, 100000, 1000, 1000, "tutor.v1", LONG_AGO);
        feedback(s1, "OK", RECENT);
        feedback(s2, "INSUFFICIENT", RECENT);
        feedback(s4, "FAILED", RECENT);
        feedback(s5, "OK", LONG_AGO);
        for (int ms : new int[] {1000, 2000, 3000, 4000}) {
            callLog("HINT", "OK", ms, RECENT);
        }
        callLog("HINT", "INVALID", 5000, RECENT);
        callLog("HINT", "ERROR", 30000, RECENT);
        callLog("HINT", "ERROR", 30000, YESTERDAY);
        for (int i = 0; i < 3; i++) {
            callLog("HINT", "LIMIT", null, RECENT);
        }
        callLog("HINT", "OK", 99999, LONG_AGO);
        callLog("MEMORY", "OK", 2000, RECENT);
        callLog("MEMORY", "OK", 4000, RECENT);
        callLog("MEMORY", "INVALID", 6000, RECENT);
        callLog("MEMORY", "ERROR", 30000, RECENT);
        callLog("MEMORY", "OK", 99999, LONG_AGO);
    }

    @Test
    @DisplayName("Buổi: đếm theo trạng thái, buổi tiếp tục, số người học, số lượt trung bình của buổi đã đóng; buổi cũ ngoài khoảng bị loại, vào lại khi tăng số ngày")
    void sessions() {
        var admin = newAdmin();
        seed();

        var r = adminGet(admin, "/metrics/ai?days=7");

        assertThat(r.status()).as(r.body()).isEqualTo(200);
        assertThat(r.<Integer>at("$.days")).isEqualTo(7);
        assertThat(r.<Number>at("$.sessions.total").longValue()).isEqualTo(5);
        assertThat(r.<Number>at("$.sessions.active").longValue()).isEqualTo(1);
        assertThat(r.<Number>at("$.sessions.ended").longValue()).isEqualTo(3);
        assertThat(r.<Number>at("$.sessions.abandoned").longValue()).isEqualTo(1);
        assertThat(r.<Number>at("$.sessions.resumed").longValue()).isEqualTo(1);
        assertThat(r.<Number>at("$.sessions.learners").longValue()).as("u1 và u2 (u3 chỉ có buổi cũ)").isEqualTo(2);
        assertThat(r.<Number>at("$.sessions.avgTurns").doubleValue()).as("(4 + 2 + 6 + 0) / 4, không tính buổi đang chạy").isEqualTo(3.0);

        var wide = adminGet(admin, "/metrics/ai?days=30");
        assertThat(wide.<Number>at("$.sessions.total").longValue()).isEqualTo(6);
        assertThat(wide.<Number>at("$.sessions.learners").longValue()).isEqualTo(3);
    }

    @Test
    @DisplayName("Lời đáp: thành công, hỏng, bị ngắt (lượt đang chờ không tính); tỉ lệ lỗi; độ trễ và TTFT trung bình, p50, p95; token; tốc độ sinh")
    void replies() {
        var admin = newAdmin();
        seed();

        var r = adminGet(admin, "/metrics/ai");

        assertThat(r.<Integer>at("$.days")).as("mặc định 7 ngày").isEqualTo(7);
        assertThat(r.<Number>at("$.replies.done").longValue()).isEqualTo(5);
        assertThat(r.<Number>at("$.replies.failed").longValue()).isEqualTo(1);
        assertThat(r.<Number>at("$.replies.cancelled").longValue()).isEqualTo(2);
        assertThat(r.<Number>at("$.replies.errorRate").doubleValue()).as("1 / (5 + 1), lượt bị ngắt không tính").isEqualTo(0.167, within(0.0005));
        assertThat(r.<Number>at("$.replies.latencyMs.avg").doubleValue()).isEqualTo(3000.0);
        assertThat(r.<Number>at("$.replies.latencyMs.p50").doubleValue()).isEqualTo(3000.0);
        assertThat(r.<Number>at("$.replies.latencyMs.p95").doubleValue()).as("1000..5000, vị trí 3,8 của 0..4").isEqualTo(4800.0);
        assertThat(r.<Number>at("$.replies.ttftMs.avg").doubleValue()).isEqualTo(700.0);
        assertThat(r.<Number>at("$.replies.ttftMs.p50").doubleValue()).isEqualTo(700.0);
        assertThat(r.<Number>at("$.replies.ttftMs.p95").doubleValue()).isEqualTo(880.0);
        assertThat(r.<Number>at("$.replies.tokensIn").longValue()).as("chỉ lời đáp thành công, không tính buổi cũ").isEqualTo(500);
        assertThat(r.<Number>at("$.replies.tokensOut").longValue()).isEqualTo(100);
        assertThat(r.<Number>at("$.replies.avgTokensPerSecond").doubleValue()).as("trung bình của 20, 10, 6,67, 5, 4 token/giây").isEqualTo(9.1);
    }

    @Test
    @DisplayName("Kiểm lỗi và nhận xét cuối buổi: số thành công, hỏng, đang chờ và tỉ lệ hỏng (nhận xét: hỏng chia cho có điểm cộng hỏng, buổi chưa đủ dữ liệu tính riêng)")
    void checksAndFeedbacks() {
        var admin = newAdmin();
        seed();

        var r = adminGet(admin, "/metrics/ai");

        assertThat(r.<Number>at("$.corrections.done").longValue()).isEqualTo(6);
        assertThat(r.<Number>at("$.corrections.failed").longValue()).isEqualTo(1);
        assertThat(r.<Number>at("$.corrections.pending").longValue()).isEqualTo(2);
        assertThat(r.<Number>at("$.corrections.failRate").doubleValue()).isEqualTo(0.143, within(0.0005));
        assertThat(r.<Number>at("$.feedbacks.ok").longValue()).as("không tính nhận xét cũ").isEqualTo(1);
        assertThat(r.<Number>at("$.feedbacks.insufficient").longValue()).isEqualTo(1);
        assertThat(r.<Number>at("$.feedbacks.failed").longValue()).isEqualTo(1);
        assertThat(r.<Number>at("$.feedbacks.failRate").doubleValue()).as("1 / (1 + 1)").isEqualTo(0.5);
    }

    @Test
    @DisplayName("Gợi ý và bộ nhớ (nhật ký gọi mô hình): số lượt theo kết quả, tỉ lệ hỏng, số lần hết lượt dùng AI (chỉ gợi ý), độ trễ của lượt có trả lời; hai loại và lượt cũ không lẫn nhau")
    void hintsAndMemory() {
        var admin = newAdmin();
        seed();

        var r = adminGet(admin, "/metrics/ai");

        assertThat(r.<Number>at("$.hints.calls").longValue()).as("OK 4 + INVALID 1 + ERROR 2, không tính LIMIT và lượt cũ").isEqualTo(7);
        assertThat(r.<Number>at("$.hints.ok").longValue()).isEqualTo(4);
        assertThat(r.<Number>at("$.hints.invalid").longValue()).isEqualTo(1);
        assertThat(r.<Number>at("$.hints.error").longValue()).isEqualTo(2);
        assertThat(r.<Number>at("$.hints.limited").longValue()).isEqualTo(3);
        assertThat(r.<Number>at("$.hints.failRate").doubleValue()).as("(1 + 2) / 7").isEqualTo(0.429, within(0.0005));
        assertThat(r.<Number>at("$.hints.latencyMs.avg").doubleValue()).as("1000..5000: OK và INVALID, không tính lượt lỗi 30000").isEqualTo(3000.0);
        assertThat(r.<Number>at("$.hints.latencyMs.p50").doubleValue()).isEqualTo(3000.0);
        assertThat(r.<Number>at("$.hints.latencyMs.p95").doubleValue()).isEqualTo(4800.0);
        assertThat(r.<Number>at("$.memory.calls").longValue()).isEqualTo(4);
        assertThat(r.<Number>at("$.memory.ok").longValue()).isEqualTo(2);
        assertThat(r.<Number>at("$.memory.invalid").longValue()).isEqualTo(1);
        assertThat(r.<Number>at("$.memory.error").longValue()).isEqualTo(1);
        assertThat(r.<Number>at("$.memory.limited").longValue()).isZero();
        assertThat(r.<Number>at("$.memory.failRate").doubleValue()).isEqualTo(0.5);
        assertThat(r.<Number>at("$.memory.latencyMs.avg").doubleValue()).isEqualTo(4000.0);
        assertThat(r.<Number>at("$.memory.latencyMs.p95").doubleValue()).isEqualTo(5800.0);
    }

    @Test
    @DisplayName("Mô hình và phiên bản lời dặn: nhiều lời đáp nhất trước, mô hình dự phòng xuất hiện riêng, lời đáp không ghi nhà cung cấp và buổi cũ không lọt vào")
    void modelsAndPromptVersions() {
        var admin = newAdmin();
        seed();

        var r = adminGet(admin, "/metrics/ai");

        assertThat(r.<List<String>>at("$.models[*].model")).containsExactly("model-a", "model-b");
        assertThat(r.<List<String>>at("$.models[*].provider")).containsExactly("FREE_API", "FREE_API");
        assertThat(r.<List<Number>>at("$.models[*].replies").stream().map(Number::longValue)).containsExactly(4L, 1L);
        assertThat(r.<Number>at("$.models[0].avgLatencyMs").doubleValue()).isEqualTo(2500.0);
        assertThat(r.<Number>at("$.models[0].avgTtftMs").doubleValue()).isEqualTo(650.0);
        assertThat(r.<Number>at("$.models[1].avgLatencyMs").doubleValue()).isEqualTo(5000.0);
        assertThat(r.<List<String>>at("$.promptVersions[*].version")).containsExactly("tutor.v1", "tutor.v2");
        assertThat(r.<List<Number>>at("$.promptVersions[*].replies").stream().map(Number::longValue)).containsExactly(4L, 1L);
    }

    @Test
    @DisplayName("Hạn mức hôm nay: số buổi, hạn mức mỗi người, số người đã hết hạn mức; số lượt gọi mô hình hôm nay (Redis, ngày Thái Bình Dương) theo mô hình, nhiều nhất trước, không lẫn ngày khác")
    void quotaToday() {
        var admin = newAdmin();
        seed();
        String pacificToday = LocalDate.now(ZoneId.of("America/Los_Angeles")).toString();
        redis.opsForValue().set("ai:llm:calls:model-b:" + pacificToday, "3");
        redis.opsForValue().set("ai:llm:calls:model-a:" + pacificToday, "7");
        redis.opsForValue().set("ai:llm:calls:model-a:2020-01-01", "400");

        var r = adminGet(admin, "/metrics/ai");

        assertThat(r.<Number>at("$.quota.sessionsToday").longValue()).as("4 buổi hôm nay: buổi bắt đầu hôm qua và buổi 10 ngày trước không tính").isEqualTo(4);
        assertThat(r.<Integer>at("$.quota.perUserDailyLimit")).isEqualTo(quota.limit());
        assertThat(r.<Number>at("$.quota.usersAtLimitToday").longValue()).as("u1 có 3 buổi hôm nay (hạn mức thử là 3)").isEqualTo(1);
        assertThat(r.<List<String>>at("$.quota.llmCallsToday[*].model")).containsExactly("model-a", "model-b");
        assertThat(r.<List<Number>>at("$.quota.llmCallsToday[*].calls").stream().map(Number::longValue)).containsExactly(7L, 3L);
        assertThat(r.<List<Number>>at("$.quota.llmCallsToday[*].dailyBudget").stream().map(Number::intValue)).containsOnly(dailyBudget);
    }

    @Test
    @DisplayName("Chưa có dữ liệu: mọi số đếm bằng 0, tỉ lệ và thời gian là null, danh sách rỗng (API vẫn 200)")
    void empty() {
        var admin = newAdmin();

        var r = adminGet(admin, "/metrics/ai");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<Number>at("$.sessions.total").longValue()).isZero();
        assertThat(r.<Object>at("$.sessions.avgTurns")).isNull();
        assertThat(r.<Number>at("$.replies.done").longValue()).isZero();
        assertThat(r.<Object>at("$.replies.errorRate")).isNull();
        assertThat(r.<Object>at("$.replies.latencyMs.p95")).isNull();
        assertThat(r.<Object>at("$.replies.ttftMs.avg")).isNull();
        assertThat(r.<Object>at("$.replies.avgTokensPerSecond")).isNull();
        assertThat(r.<Object>at("$.corrections.failRate")).isNull();
        assertThat(r.<Object>at("$.feedbacks.failRate")).isNull();
        assertThat(r.<Number>at("$.hints.calls").longValue()).isZero();
        assertThat(r.<Number>at("$.hints.limited").longValue()).isZero();
        assertThat(r.<Object>at("$.hints.failRate")).isNull();
        assertThat(r.<Object>at("$.hints.latencyMs.avg")).isNull();
        assertThat(r.<Number>at("$.memory.calls").longValue()).isZero();
        assertThat(r.<Object>at("$.memory.failRate")).isNull();
        assertThat(r.<List<Object>>at("$.models")).isEmpty();
        assertThat(r.<List<Object>>at("$.promptVersions")).isEmpty();
        assertThat(r.<Number>at("$.quota.sessionsToday").longValue()).isZero();
        assertThat(r.<List<Object>>at("$.quota.llmCallsToday")).isEmpty();
    }

    @Test
    @DisplayName("days phải từ 1 đến 90 (400 VALIDATION_ERROR); chưa đăng nhập 401, người dùng thường 403")
    void validationAndAuthorization() {
        var admin = newAdmin();
        var user = newVerifiedAccount();

        for (String days : new String[] {"0", "91", "-3"}) {
            var r = adminGet(admin, "/metrics/ai?days=" + days);
            assertThat(r.status()).as(days).isEqualTo(400);
            assertThat(r.code()).isEqualTo("VALIDATION_ERROR");
        }
        assertThat(adminGet(admin, "/metrics/ai?days=1").status()).isEqualTo(200);
        assertThat(adminGet(admin, "/metrics/ai?days=90").status()).isEqualTo(200);
        assertThat(api.get("/api/admin/metrics/ai").status()).isEqualTo(401);
        assertThat(api.get("/api/admin/metrics/ai", user.accessToken()).status()).isEqualTo(403);
    }
}

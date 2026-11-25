package com.pairup.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.pairup.messaging.Queues;
import com.pairup.report.triage.ReportTriageWorker;
import com.pairup.support.AdminTestBase;
import com.pairup.support.Api;
import com.pairup.support.ProgrammableMlClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/**
 * Admin chấm lại điểm AI của báo cáo lỗi: một báo cáo và tất cả báo cáo lỗi (kèm dọn hàng thư chết). Bật ml-service (mode=http) nhưng tắt bộ nhận hàng đợi
 * (pairup.ml.listener-enabled=false) để test tự gọi worker và để không có bộ nhận nào ăn tin của các test khác dùng hàng đợi report.triage.
 * Trường hợp ml-service tắt (mặc định) ở {@link AdminReportTest}.
 */
@TestPropertySource(properties = {"pairup.ml.mode=http", "pairup.ml.listener-enabled=false"})
class AdminRetriageTest extends AdminTestBase {

    @Autowired ProgrammableMlClient ml;
    @Autowired ReportTriageWorker worker;
    @Autowired RabbitTemplate rabbit;

    @BeforeEach
    void clean() {
        ml.reset();
        jdbc.update("delete from outbox_event where routing_key = ?", Queues.REPORT_TRIAGE);
        rabbitAdmin.purgeQueue(Queues.dlq(Queues.REPORT_TRIAGE), false);
    }

    /** Báo cáo theo cuộc trò chuyện dựng thẳng bằng SQL với ai_status cho trước. Trả mã báo cáo. */
    private long report(Account reporter, Account reported, String aiStatus) {
        long conv = openConv(reporter, reported);
        return jdbc.queryForObject("insert into report (reporter_id, reported_id, conversation_id, reason, ai_status, ai_label, ai_score, ai_reason, ai_messages_scored, ai_messages_toxic)"
                        + " values (?, ?, ?, 'INSULT', ?, 'TOXIC', 0.9, 'lý do cũ', 4, 2) returning id",
                Long.class, userId(reporter.email()), userId(reported.email()), conv, aiStatus);
    }

    private Map<String, Object> row(long id) {
        return jdbc.queryForMap("select status, ai_status, ai_label, ai_score, ai_reason, ai_messages_scored, ai_messages_toxic from report where id = ?", id);
    }

    private List<String> jobs() {
        return jdbc.queryForList("select payload::text from outbox_event where routing_key = ? order by id", String.class, Queues.REPORT_TRIAGE);
    }

    private int audit(long id) {
        return jdbc.queryForObject("select count(*) from admin_action_log where action = 'RETRIAGE_REPORT' and target_type = 'REPORT' and target_id = ?", Integer.class, String.valueOf(id));
    }

    private void dlq(int n) {
        for (int i = 0; i < n; i++) {
            rabbit.convertAndSend("", Queues.dlq(Queues.REPORT_TRIAGE), "việc lỗi " + i);
        }
        await().atMost(Duration.ofSeconds(10)).until(() -> rabbitAdmin.getQueueInfo(Queues.dlq(Queues.REPORT_TRIAGE)).getMessageCount() == n);
    }

    // ------------------------------------------------------------------ một báo cáo

    @Test
    @DisplayName("Chấm lại báo cáo FAILED: ai_status thành PENDING, điểm và lý do cũ bị xóa, xếp đúng một việc report.triage, ghi nhật ký, status xử lý không đổi")
    void retriageFailedReport() {
        var admin = newAdmin();
        long id = report(newVerifiedAccount(), newVerifiedAccount(), "FAILED");

        var r = adminPost(admin, "/reports/" + id + "/retriage", null);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.aiStatus")).isEqualTo("PENDING");
        assertThat(r.<Object>at("$.aiScore")).isNull();
        Map<String, Object> row = row(id);
        assertThat(row.get("ai_status")).isEqualTo("PENDING");
        assertThat(row.get("ai_label")).isNull();
        assertThat(row.get("ai_score")).isNull();
        assertThat(row.get("ai_reason")).isNull();
        assertThat(row.get("ai_messages_scored")).isNull();
        assertThat(row.get("ai_messages_toxic")).isNull();
        assertThat(row.get("status")).as("báo cáo vẫn chờ admin quyết").isEqualTo("PENDING");
        assertThat(jobs()).hasSize(1);
        assertThat(jobs().get(0).replace(" ", "")).isEqualTo("{\"reportId\":" + id + "}");
        assertThat(audit(id)).isEqualTo(1);
    }

    @Test
    @DisplayName("Báo cáo chưa được chấm (NONE, ví dụ gửi khi chưa bật ml-service) cũng chấm lại được")
    void retriageNoneReport() {
        var admin = newAdmin();
        long id = report(newVerifiedAccount(), newVerifiedAccount(), "NONE");

        assertThat(adminPost(admin, "/reports/" + id + "/retriage", null).status()).isEqualTo(200);

        assertThat(row(id).get("ai_status")).isEqualTo("PENDING");
        assertThat(jobs()).hasSize(1);
    }

    @Test
    @DisplayName("Báo cáo đã chấm xong (DONE) hoặc đang chờ chấm (PENDING): 409 AI_NOT_RETRIABLE, không đổi gì, không xếp việc, không ghi nhật ký")
    void notRetriable() {
        var admin = newAdmin();
        long done = report(newVerifiedAccount(), newVerifiedAccount(), "DONE");
        long pending = report(newVerifiedAccount(), newVerifiedAccount(), "PENDING");

        for (long id : new long[] {done, pending}) {
            var r = adminPost(admin, "/reports/" + id + "/retriage", null);

            assertThat(r.status()).isEqualTo(409);
            assertThat(r.code()).isEqualTo("AI_NOT_RETRIABLE");
            assertThat(audit(id)).isZero();
        }
        assertThat(row(done).get("ai_label")).isEqualTo("TOXIC");
        assertThat(jobs()).isEmpty();
    }

    @Test
    @DisplayName("Báo cáo theo buổi ghép cặp (gọi tiếng) không có chat chữ: 409 NO_TEXT_TO_SCORE")
    void sessionReportHasNothingToScore() {
        var admin = newAdmin();
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        UUID match = matchSession(a, b, "ENDED", "END", null, null, ago(1), 120, null);
        UUID room = jdbc.queryForObject("select id from call_session where match_session_id = ?", UUID.class, match);
        long id = jdbc.queryForObject("insert into report (reporter_id, reported_id, call_session_id, reason, ai_status) values (?, ?, ?, 'INSULT', 'NONE') returning id",
                Long.class, userId(a.email()), userId(b.email()), room);

        var r = adminPost(admin, "/reports/" + id + "/retriage", null);

        assertThat(r.status()).isEqualTo(409);
        assertThat(r.code()).isEqualTo("NO_TEXT_TO_SCORE");
        assertThat(jobs()).isEmpty();
    }

    @Test
    @DisplayName("Không có báo cáo: 404; chưa đăng nhập: 401; người dùng thường: 403")
    void errorsAndAuthorization() {
        var admin = newAdmin();
        var user = newVerifiedAccount();

        assertThat(adminPost(admin, "/reports/987654321/retriage", null).status()).isEqualTo(404);
        assertThat(api.post("/api/admin/reports/1/retriage", null).status()).isEqualTo(401);
        assertThat(api.post("/api/admin/reports/1/retriage", null, user.accessToken()).status()).isEqualTo(403);
        assertThat(api.post("/api/admin/reports/retriage-failed", null).status()).isEqualTo(401);
        assertThat(api.post("/api/admin/reports/retriage-failed", null, user.accessToken()).status()).isEqualTo(403);
    }

    @Test
    @DisplayName("Hai admin cùng bấm chấm lại một báo cáo: đúng một người thắng (200), người kia 409, chỉ xếp một việc")
    void onlyOneWinsWhenTwoAdminsClickTogether() {
        var admin1 = newAdmin();
        var admin2 = newAdmin();
        long id = report(newVerifiedAccount(), newVerifiedAccount(), "FAILED");

        CompletableFuture<Api.Resp> first = CompletableFuture.supplyAsync(() -> adminPost(admin1, "/reports/" + id + "/retriage", null));
        CompletableFuture<Api.Resp> second = CompletableFuture.supplyAsync(() -> adminPost(admin2, "/reports/" + id + "/retriage", null));

        List<Integer> statuses = List.of(first.join().status(), second.join().status());
        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        assertThat(jobs()).hasSize(1);
        assertThat(audit(id)).isEqualTo(1);
    }

    @Test
    @DisplayName("Đường đi đủ: chấm lại -> việc xếp trong hộp thư đi -> worker chấm lại -> ai_status DONE có điểm mới")
    void retriageThenWorkerScores() {
        var admin = newAdmin();
        var reporter = newVerifiedAccount();
        var reported = newVerifiedAccount();
        long id = report(reporter, reported, "FAILED");
        long conv = openConv(reporter, reported);         // tin gửi TRƯỚC lúc báo cáo (worker chỉ chấm tin đến lúc báo cáo)
        jdbc.update("insert into direct_message (conversation_id, sender_id, content, client_msg_id, created_at) values (?, ?, 'You are an idiot', ?, now() - interval '1 minute')", conv, userId(reported.email()), UUID.randomUUID().toString());
        assertThat(adminPost(admin, "/reports/" + id + "/retriage", null).status()).isEqualTo(200);

        worker.onMessage(MessageBuilder.withBody(jobs().get(0).getBytes(StandardCharsets.UTF_8)).build());

        Map<String, Object> row = row(id);
        assertThat(row.get("ai_status")).isEqualTo("DONE");
        assertThat(row.get("ai_label")).isEqualTo("TOXIC");
        assertThat(row.get("ai_messages_scored")).isEqualTo(1);
        assertThat(row.get("ai_messages_toxic")).isEqualTo(1);
    }

    // ------------------------------------------------------------------ chấm lại tất cả

    @Test
    @DisplayName("Chấm lại tất cả: chỉ báo cáo FAILED nhắm vào cuộc trò chuyện được xếp lại; DONE và NONE giữ nguyên; hàng thư chết được dọn; một dòng nhật ký")
    void retriageAllFailed() {
        var admin = newAdmin();
        long failed1 = report(newVerifiedAccount(), newVerifiedAccount(), "FAILED");
        long failed2 = report(newVerifiedAccount(), newVerifiedAccount(), "FAILED");
        long done = report(newVerifiedAccount(), newVerifiedAccount(), "DONE");
        long none = report(newVerifiedAccount(), newVerifiedAccount(), "NONE");
        dlq(3);

        var r = adminPost(admin, "/reports/retriage-failed", null);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<Number>at("$.requeued").intValue()).isEqualTo(2);
        assertThat(r.<Number>at("$.deadLettersPurged").intValue()).isEqualTo(3);
        assertThat(row(failed1).get("ai_status")).isEqualTo("PENDING");
        assertThat(row(failed2).get("ai_status")).isEqualTo("PENDING");
        assertThat(row(done).get("ai_status")).isEqualTo("DONE");
        assertThat(row(none).get("ai_status")).isEqualTo("NONE");
        assertThat(jobs().stream().map(j -> j.replaceAll("\\D", "")).toList()).containsExactly(String.valueOf(failed1), String.valueOf(failed2));
        assertThat(rabbitAdmin.getQueueInfo(Queues.dlq(Queues.REPORT_TRIAGE)).getMessageCount()).as("hàng thư chết đã sạch").isZero();
        assertThat(jdbc.queryForObject("select count(*) from admin_action_log where action = 'RETRIAGE_REPORT' and target_id = 'all-failed'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select detail ->> 'reason' from admin_action_log where action = 'RETRIAGE_REPORT' and target_id = 'all-failed'", String.class)).contains("2");
    }

    @Test
    @DisplayName("Chấm lại tất cả: báo cáo FAILED theo buổi gọi tiếng (không có chat chữ) không được xếp lại")
    void retriageAllSkipsSessionReports() {
        var admin = newAdmin();
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        UUID match = matchSession(a, b, "ENDED", "END", null, null, ago(1), 120, null);
        UUID room = jdbc.queryForObject("select id from call_session where match_session_id = ?", UUID.class, match);
        long session = jdbc.queryForObject("insert into report (reporter_id, reported_id, call_session_id, reason, ai_status) values (?, ?, ?, 'INSULT', 'FAILED') returning id",
                Long.class, userId(a.email()), userId(b.email()), room);

        var r = adminPost(admin, "/reports/retriage-failed", null);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<Number>at("$.requeued").intValue()).isZero();
        assertThat(row(session).get("ai_status")).isEqualTo("FAILED");
        assertThat(jobs()).isEmpty();
    }

    @Test
    @DisplayName("Hai admin cùng bấm chấm lại tất cả: mỗi báo cáo lỗi chỉ được xếp lại MỘT lần (tổng số việc bằng số báo cáo, không nhân đôi)")
    void concurrentRetriageAllDoesNotDuplicateJobs() {
        var admin1 = newAdmin();
        var admin2 = newAdmin();
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        int total = 40;
        for (int i = 0; i < total; i++) {                  // 40 người báo cáo khác nhau (tạo bằng SQL cho nhanh) cùng báo cáo một cuộc trò chuyện
            long reporter = insertUser("bulk" + i + "@test.local", "ACTIVE", true);
            jdbc.update("insert into report (reporter_id, reported_id, conversation_id, reason, ai_status) values (?, ?, ?, 'INSULT', 'FAILED')", reporter, userId(b.email()), conv);
        }

        CompletableFuture<Api.Resp> first = CompletableFuture.supplyAsync(() -> adminPost(admin1, "/reports/retriage-failed", null));
        CompletableFuture<Api.Resp> second = CompletableFuture.supplyAsync(() -> adminPost(admin2, "/reports/retriage-failed", null));

        Api.Resp r1 = first.join();
        Api.Resp r2 = second.join();
        assertThat(r1.status()).isEqualTo(200);
        assertThat(r2.status()).isEqualTo(200);
        assertThat(r1.<Number>at("$.requeued").intValue() + r2.<Number>at("$.requeued").intValue()).as("mỗi báo cáo chỉ một người xếp lại").isEqualTo(total);
        assertThat(jobs()).hasSize(total);
        assertThat(jobs().stream().distinct().count()).as("không có mã báo cáo nào bị xếp hai lần").isEqualTo(total);
        assertThat(jdbc.queryForObject("select count(*) from report where ai_status = 'PENDING'", Integer.class)).isEqualTo(total);
    }

    @Test
    @DisplayName("Chấm lại tất cả khi không có báo cáo lỗi: 200, requeued = 0, không xếp việc")
    void retriageAllWithNothingFailed() {
        var admin = newAdmin();
        report(newVerifiedAccount(), newVerifiedAccount(), "DONE");

        var r = adminPost(admin, "/reports/retriage-failed", null);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<Number>at("$.requeued").intValue()).isZero();
        assertThat(jobs()).isEmpty();
    }
}

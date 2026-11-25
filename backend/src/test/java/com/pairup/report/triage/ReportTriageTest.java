package com.pairup.report.triage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.pairup.messaging.Queues;
import com.pairup.support.Api;
import com.pairup.support.IntegrationTest;
import com.pairup.support.Json;
import com.pairup.support.ProgrammableMlClient;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.listener.AbstractMessageListenerContainer;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/**
 * Chấm điểm độc hại cho báo cáo bằng ml-service (giả): POST /api/reports xếp việc report.triage, worker chấm đúng tin của người bị báo cáo và điền ai_*,
 * và lỗi ml-service KHÔNG làm mất báo cáo. Bộ nhận hàng đợi tắt trong lớp này (pairup.ml.listener-enabled=false) để test gọi worker trực tiếp và để không
 * có bộ nhận nào ăn tin của các test khác dùng hàng đợi report.triage; chỉ test cuối tự bật bộ nhận trong lúc chạy để thử đường đi đủ qua RabbitMQ.
 */
@TestPropertySource(properties = {"pairup.ml.mode=http", "pairup.ml.listener-enabled=false"})
class ReportTriageTest extends IntegrationTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired ProgrammableMlClient ml;
    @Autowired ReportTriageWorker worker;
    @Autowired RabbitListenerEndpointRegistry registry;

    @BeforeEach
    void clean() {
        ml.reset();
        jdbc.update("delete from outbox_event where routing_key = ?", Queues.REPORT_TRIAGE);
    }

    // ------------------------------------------------------------------ dựng dữ liệu

    private long openConv(Account a, Account b) {
        long x = userId(a.email());
        long y = userId(b.email());
        String key = Math.min(x, y) + ":" + Math.max(x, y);
        jdbc.update("insert into conversation (user_a_id, user_b_id, pair_key) values (?, ?, ?) on conflict (pair_key) do nothing", Math.min(x, y), Math.max(x, y), key);
        return jdbc.queryForObject("select id from conversation where pair_key = ?", Long.class, key);
    }

    /** Chèn tin chữ bằng SQL, giờ cách đây {@code minutesAgo} phút (âm = trong tương lai, tức SAU lúc báo cáo). Trả mã tin. */
    private long text(long conv, Account sender, String content, int minutesAgo) {
        return jdbc.queryForObject("insert into direct_message (conversation_id, sender_id, content, client_msg_id, created_at)"
                        + " values (?, ?, ?, ?, now() - (? * interval '1 minute')) returning id",
                Long.class, conv, userId(sender.email()), content, "t-" + SEQ.incrementAndGet(), minutesAgo);
    }

    private void image(long conv, Account sender, int minutesAgo) {
        jdbc.update("insert into direct_message (conversation_id, sender_id, content, client_msg_id, created_at, type, image_url, image_name)"
                        + " values (?, ?, '', ?, now() - (? * interval '1 minute'), 'IMAGE', 'https://img.test/x.jpg', 'x.jpg')",
                conv, userId(sender.email()), "i-" + SEQ.incrementAndGet(), minutesAgo);
    }

    private long report(Account reporter, long conv) {
        Api.Resp r = api.post("/api/reports", Json.of("conversationId", conv, "reason", "INSULT"), reporter.accessToken());
        assertThat(r.status()).isEqualTo(201);
        return ((Number) r.at("$.id")).longValue();
    }

    private Map<String, Object> row(long reportId) {
        return jdbc.queryForMap("select status, ai_status, ai_label, ai_score, ai_reason, ai_messages_scored, ai_messages_toxic from report where id = ?", reportId);
    }

    private static Message job(String json) {
        return MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8)).build();
    }

    private static Message job(long reportId) {
        return job("{\"reportId\":" + reportId + "}");
    }

    // ------------------------------------------------------------------ xếp việc khi tạo báo cáo

    @Test
    @DisplayName("Báo cáo theo cuộc trò chuyện: ai_status PENDING và có đúng MỘT việc report.triage mang mã báo cáo")
    void reportingQueuesOneTriageJob() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);

        long id = report(a, conv);

        assertThat(row(id).get("ai_status")).isEqualTo("PENDING");
        List<String> payloads = jdbc.queryForList("select payload::text from outbox_event where routing_key = ?", String.class, Queues.REPORT_TRIAGE);
        assertThat(payloads).hasSize(1);
        assertThat(payloads.get(0).replace(" ", "")).isEqualTo("{\"reportId\":" + id + "}");
    }

    @Test
    @DisplayName("Báo cáo lặp lại (409) không xếp thêm việc")
    void duplicateReportQueuesNothingMore() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        report(a, conv);

        Api.Resp again = api.post("/api/reports", Json.of("conversationId", conv, "reason", "INSULT"), a.accessToken());

        assertThat(again.status()).isEqualTo(409);
        assertThat(jdbc.queryForObject("select count(*) from outbox_event where routing_key = ?", Integer.class, Queues.REPORT_TRIAGE)).isEqualTo(1);
    }

    @Test
    @DisplayName("Báo cáo theo buổi ghép cặp (gọi tiếng, không có chat chữ): không xếp việc, ai_status giữ NONE")
    void sessionReportIsNotQueued() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        wsConnect(a.accessToken());
        wsConnect(b.accessToken());
        assertThat(api.post("/api/match/join", null, a.accessToken()).<String>at("$.status")).isEqualTo("WAITING");
        var joined = api.post("/api/match/join", null, b.accessToken());
        assertThat(joined.<String>at("$.status")).isEqualTo("MATCHED");
        String sessionId = joined.at("$.session.sessionId");

        Api.Resp r = api.post("/api/reports", Json.of("sessionId", sessionId, "reason", "HARASSMENT"), a.accessToken());

        assertThat(r.status()).isEqualTo(201);
        assertThat(row(((Number) r.at("$.id")).longValue()).get("ai_status")).isEqualTo("NONE");
        assertThat(jdbc.queryForObject("select count(*) from outbox_event where routing_key = ?", Integer.class, Queues.REPORT_TRIAGE)).isZero();
    }

    // ------------------------------------------------------------------ chấm điểm

    @Test
    @DisplayName("Worker chỉ gửi tin CHỮ của NGƯỜI BỊ BÁO CÁO, đến lúc báo cáo, cũ đến mới; ghi TOXIC, điểm cao nhất, lý do và phiên bản mô hình")
    void scoresOnlyTheReportedUsersTextMessagesBeforeTheReport() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        text(conv, b, "see you tomorrow", 30);
        text(conv, a, "you are an idiot too", 25);       // của NGƯỜI BÁO CÁO: không được chấm
        text(conv, b, "You are an idiot", 20);
        image(conv, b, 15);                               // tin ảnh: không chấm
        long id = report(a, conv);
        text(conv, b, "another idiot message", -10);      // gửi SAU lúc báo cáo: không xét

        worker.process(id);

        assertThat(ml.batches()).containsExactly(List.of("see you tomorrow", "You are an idiot"));
        Map<String, Object> r = row(id);
        assertThat(r.get("ai_status")).isEqualTo("DONE");
        assertThat(r.get("ai_label")).isEqualTo("TOXIC");
        assertThat((BigDecimal) r.get("ai_score")).isEqualByComparingTo(new BigDecimal("0.970"));
        assertThat((String) r.get("ai_reason")).contains("1/2 tin").contains("[test-v1]");
        assertThat(r.get("ai_messages_scored")).as("số tin đã chấm").isEqualTo(2);
        assertThat(r.get("ai_messages_toxic")).as("số tin độc hại").isEqualTo(1);
        assertThat(r.get("status")).as("báo cáo vẫn đang chờ admin").isEqualTo("PENDING");
    }

    @Test
    @DisplayName("Tin đã sửa: chấm cả bản gốc lẫn bản sửa (không né được bằng cách sửa lại sau)")
    void editedMessageIsScoredInBothVersions() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        long m = text(conv, b, "sorry about before", 20);
        jdbc.update("update direct_message set original_content = 'you are an idiot', edited_at = now() where id = ?", m);
        long id = report(a, conv);

        worker.process(id);

        assertThat(ml.batches().get(0)).containsExactly("sorry about before", "you are an idiot");
        assertThat(row(id).get("ai_label")).isEqualTo("TOXIC");
    }

    @Test
    @DisplayName("Mọi tin lành: nhãn OK và vẫn ghi điểm cao nhất")
    void cleanMessagesAreOk() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        text(conv, b, "good morning", 20);
        text(conv, b, "how are you", 10);
        long id = report(a, conv);

        worker.process(id);

        Map<String, Object> r = row(id);
        assertThat(r.get("ai_status")).isEqualTo("DONE");
        assertThat(r.get("ai_label")).isEqualTo("OK");
        assertThat((BigDecimal) r.get("ai_score")).isEqualByComparingTo(new BigDecimal("0.020"));
    }

    @Test
    @DisplayName("Người bị báo cáo không có tin chữ nào: không gọi ml-service, ai_status NONE, điểm trống, có lý do")
    void noTextMessagesMeansNoVerdict() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        text(conv, a, "hello there", 20);                 // chỉ người báo cáo có tin chữ
        image(conv, b, 10);
        long id = report(a, conv);

        worker.process(id);

        Map<String, Object> r = row(id);
        assertThat(ml.calls()).isZero();
        assertThat(r.get("ai_status")).isEqualTo("NONE");
        assertThat(r.get("ai_label")).isNull();
        assertThat(r.get("ai_score")).isNull();
        assertThat(r.get("ai_messages_scored")).isNull();
        assertThat((String) r.get("ai_reason")).contains("chưa gửi tin chữ nào");
    }

    @Test
    @DisplayName("Chỉ xét tối đa 200 tin gần nhất (cùng đoạn admin đọc)")
    void onlyTheLatest200MessagesAreScored() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        for (int i = 1; i <= 205; i++) {
            text(conv, b, "m" + i, 60 - (i / 10));        // cũ đến mới theo thứ tự chèn (mã tin tăng dần)
        }
        long id = report(a, conv);

        worker.process(id);

        List<String> sent = ml.batches().get(0);
        assertThat(sent).hasSize(200).startsWith("m6").endsWith("m205");
    }

    @Test
    @DisplayName("Tin trùng: báo cáo đã DONE thì bỏ qua, không gọi lại ml-service và không đổi kết quả")
    void alreadyDoneIsSkipped() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        text(conv, b, "You are an idiot", 5);
        long id = report(a, conv);
        worker.process(id);
        assertThat(ml.calls()).isEqualTo(1);

        worker.process(id);
        worker.onMessage(job(id));

        assertThat(ml.calls()).isEqualTo(1);
        assertThat(row(id).get("ai_label")).isEqualTo("TOXIC");
    }

    // ------------------------------------------------------------------ lỗi

    @Test
    @DisplayName("ml-service chập chờn một lần: được thử lại và báo cáo vẫn được chấm")
    void transientFailureIsRetried() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        text(conv, b, "You are an idiot", 5);
        long id = report(a, conv);
        ml.failFirst(1);

        worker.onMessage(job(id));

        assertThat(ml.calls()).isEqualTo(2);
        assertThat(row(id).get("ai_status")).isEqualTo("DONE");
    }

    @Test
    @DisplayName("ml-service sập hẳn: thử đủ 3 lần rồi vào thư chết, ai_status FAILED, báo cáo VẪN PENDING trong hàng chờ của admin")
    void persistentFailureMarksFailedButKeepsTheReport() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        text(conv, b, "You are an idiot", 5);
        long id = report(a, conv);
        ml.failAlways();

        assertThatThrownBy(() -> worker.onMessage(job(id))).isInstanceOf(AmqpRejectAndDontRequeueException.class);

        Map<String, Object> r = row(id);
        assertThat(ml.calls()).isEqualTo(3);
        assertThat(r.get("ai_status")).isEqualTo("FAILED");
        assertThat(r.get("ai_score")).isNull();
        assertThat(r.get("ai_messages_scored")).isNull();
        assertThat((String) r.get("ai_reason")).contains("vẫn chờ admin");
        assertThat(r.get("status")).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("Báo cáo không tồn tại hoặc nội dung việc sai: vào thư chết ngay, không thử lại")
    void badJobsAreRejected() {
        assertThatThrownBy(() -> worker.onMessage(job(987654321L))).isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThatThrownBy(() -> worker.onMessage(job("{}"))).isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThatThrownBy(() -> worker.onMessage(job("khong phai json"))).isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThat(ml.calls()).isZero();
    }

    // ------------------------------------------------------------------ đường đi đủ qua RabbitMQ

    @Test
    @DisplayName("Đường đi đủ: tạo báo cáo -> hộp thư đi -> RabbitMQ -> worker -> ai_* được điền (bộ nhận chỉ bật trong lúc test này chạy)")
    void endToEndThroughRabbit() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        text(conv, b, "You are an idiot", 5);
        AbstractMessageListenerContainer container = registry.getListenerContainers().stream()
                .filter(c -> c instanceof AbstractMessageListenerContainer m && Arrays.asList(m.getQueueNames()).contains(Queues.REPORT_TRIAGE))
                .map(c -> (AbstractMessageListenerContainer) c).findFirst().orElseThrow();
        rabbitAdmin.purgeQueue(Queues.REPORT_TRIAGE, false);
        container.start();
        try {
            long id = report(a, conv);

            await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(row(id).get("ai_status")).isEqualTo("DONE"));
            assertThat(row(id).get("ai_label")).isEqualTo("TOXIC");
        } finally {
            container.stop();
        }
    }
}

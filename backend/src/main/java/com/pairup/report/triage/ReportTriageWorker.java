package com.pairup.report.triage;

import com.pairup.messaging.Queues;
import com.pairup.messaging.WorkRetry;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Worker {@code report.triage}: chấm điểm độc hại cho một báo cáo bằng ml-service rồi điền {@code report.ai_status/ai_label/ai_score/ai_reason}
 * để admin xem báo cáo đáng chú ý trước. Việc nền: người báo cáo không chờ. Nội dung việc (JSON): {@code {"reportId": 123}}, do
 * {@code ReportService.create} xếp (qua hộp thư đi) trong cùng giao dịch tạo báo cáo, và chỉ khi {@code pairup.ml.mode=http}.
 *
 * <b>Xét tin nào:</b> tối đa {@code pairup.ml.max-messages} (200) tin gần nhất của cuộc trò chuyện đến lúc báo cáo (đúng đoạn admin đọc), chỉ lấy tin CHỮ do
 * NGƯỜI BỊ BÁO CÁO gửi. Tin đã sửa thì chấm cả bản gốc lẫn bản sửa (không để người gửi né bằng cách sửa lại sau). Tin ảnh không chấm. Báo cáo theo buổi gọi
 * (không có đoạn chat chữ) và người bị báo cáo chưa gửi tin chữ nào: ai_status = NONE, kèm lý do.
 *
 * <b>Lỗi KHÔNG chặn báo cáo:</b> báo cáo vẫn nằm trong hàng chờ của admin (status PENDING, không đổi). ml-service lỗi hay quá hạn thì {@link WorkRetry} thử lại; hết
 * lần thì việc sang {@code report.triage.dlq} và {@code ai_status = FAILED}. Tin trùng an toàn: báo cáo đã DONE thì bỏ qua, và việc ghi kết quả chỉ chạy khi chưa DONE.
 */
@Component
public class ReportTriageWorker {

    private static final Logger log = LoggerFactory.getLogger(ReportTriageWorker.class);

    private final NamedParameterJdbcTemplate jdbc;
    private final MlClient ml;
    private final MlSettings settings;
    private final WorkRetry retry;
    private final JsonMapper json;

    public ReportTriageWorker(NamedParameterJdbcTemplate jdbc, MlClient ml, MlSettings settings, WorkRetry retry, JsonMapper json) {
        this.jdbc = jdbc;
        this.ml = ml;
        this.settings = settings;
        this.retry = retry;
        this.json = json;
    }

    /** Báo cáo cần chấm. */
    private record Row(Long conversationId, long reportedId, Timestamp createdAt, String aiStatus) {
    }

    /** Một tin chữ của người bị báo cáo: nội dung hiện tại và bản gốc (nếu đã sửa). */
    private record Msg(String content, String original) {
    }

    @RabbitListener(queues = Queues.REPORT_TRIAGE, autoStartup = "#{@mlSettings.listenerEnabled()}")
    public void onMessage(Message message) {
        long reportId = parse(message);
        try {
            retry.run("report.triage " + reportId, () -> process(reportId));
        } catch (AmqpRejectAndDontRequeueException e) {
            markFailed(reportId);
            throw e;
        }
    }

    /** Chấm một báo cáo (lõi của worker; test gọi thẳng). Lỗi tạm thời được ném ra để thử lại. */
    void process(long reportId) {
        Row report = jdbc.query("SELECT conversation_id, reported_id, created_at, ai_status FROM report WHERE id = :id",
                new MapSqlParameterSource("id", reportId),
                (rs, i) -> new Row((Long) rs.getObject("conversation_id"), rs.getLong("reported_id"), rs.getTimestamp("created_at"), rs.getString("ai_status")))
                .stream().findFirst().orElse(null);
        if (report == null) {
            throw new AmqpRejectAndDontRequeueException("Báo cáo " + reportId + " không tồn tại");
        }
        if ("DONE".equals(report.aiStatus())) {
            log.debug("Báo cáo {} đã chấm xong, bỏ qua (tin trùng)", reportId);
            return;
        }
        if (report.conversationId() == null) {
            markNone(reportId);
            return;
        }

        List<Msg> messages = reportedMessages(report);
        // mỗi tin có thể có hai bản (hiện tại và gốc); owner[i] = chỉ số tin mà văn bản thứ i thuộc về
        List<String> texts = new ArrayList<>();
        List<Integer> owner = new ArrayList<>();
        for (int m = 0; m < messages.size(); m++) {
            Msg msg = messages.get(m);
            if (!msg.content().isBlank()) {
                texts.add(msg.content());
                owner.add(m);
            }
            if (msg.original() != null && !msg.original().isBlank() && !msg.original().equals(msg.content())) {
                texts.add(msg.original());
                owner.add(m);
            }
        }
        if (texts.isEmpty()) {
            markNone(reportId);
            return;
        }

        MlClient.Response response = ml.classify(texts);
        if (response.results().size() != texts.size()) {
            throw new MlException("ml-service trả sai số kết quả");
        }
        TriageVerdict verdict = TriageVerdict.of(bestPerMessage(messages.size(), owner, response.results()), response.modelVersion());
        int updated = jdbc.update("UPDATE report SET ai_status = 'DONE', ai_label = :label, ai_score = :score, ai_reason = :reason, "
                        + "ai_messages_scored = :scored, ai_messages_toxic = :toxic WHERE id = :id AND ai_status <> 'DONE'",
                new MapSqlParameterSource("label", verdict.label()).addValue("score", verdict.score()).addValue("reason", verdict.reason())
                        .addValue("scored", verdict.scored()).addValue("toxic", verdict.toxic()).addValue("id", reportId));
        log.info("Báo cáo {}: {} (điểm {}), {} văn bản của {} tin", reportId, verdict.label(), verdict.score(), texts.size(), messages.size());
        if (updated == 0) {
            log.debug("Báo cáo {} đã được worker khác chấm xong", reportId);
        }
    }

    /** Kết quả TỐT NHẤT của từng tin: ưu tiên bản bị coi là độc hại, rồi bản có điểm cao nhất. */
    static List<MlClient.Result> bestPerMessage(int messageCount, List<Integer> owner, List<MlClient.Result> results) {
        List<MlClient.Result> best = new ArrayList<>();
        Comparator<MlClient.Result> worse = Comparator.comparing(MlClient.Result::toxic).thenComparingDouble(MlClient.Result::score);
        for (int m = 0; m < messageCount; m++) {
            MlClient.Result top = null;
            for (int i = 0; i < owner.size(); i++) {
                if (owner.get(i) == m && (top == null || worse.compare(results.get(i), top) > 0)) {
                    top = results.get(i);
                }
            }
            if (top != null) {
                best.add(top);
            }
        }
        return best;
    }

    /** Tin chữ của người bị báo cáo trong đoạn chat đến lúc báo cáo (cùng cửa sổ admin đọc), cũ đến mới. */
    private List<Msg> reportedMessages(Row report) {
        List<Msg> all = new ArrayList<>(jdbc.query("""
                SELECT sender_id, type, content, original_content FROM direct_message
                WHERE conversation_id = :conversation AND created_at <= :until
                ORDER BY id DESC LIMIT :limit
                """, new MapSqlParameterSource("conversation", report.conversationId()).addValue("until", report.createdAt()).addValue("limit", settings.maxMessages()),
                (rs, i) -> rs.getLong("sender_id") == report.reportedId() && "TEXT".equals(rs.getString("type"))
                        ? new Msg(rs.getString("content"), rs.getString("original_content")) : null));
        all.removeIf(java.util.Objects::isNull);
        java.util.Collections.reverse(all);
        return all;
    }

    /** Không có tin chữ để chấm (hoặc báo cáo theo buổi gọi): ai_status = NONE, điểm trống, kèm lý do. */
    private void markNone(long reportId) {
        jdbc.update("UPDATE report SET ai_status = 'NONE', ai_label = NULL, ai_score = NULL, ai_reason = :reason, ai_messages_scored = NULL, ai_messages_toxic = NULL "
                        + "WHERE id = :id AND ai_status <> 'DONE'",
                new MapSqlParameterSource("reason", TriageVerdict.noMessagesReason()).addValue("id", reportId));
    }

    /** Hết số lần thử: đánh dấu FAILED (không đè báo cáo đã DONE). Báo cáo vẫn nằm trong hàng chờ của admin, chỉ thiếu điểm AI. */
    private void markFailed(long reportId) {
        jdbc.update("UPDATE report SET ai_status = 'FAILED', ai_reason = :reason WHERE id = :id AND ai_status <> 'DONE'",
                new MapSqlParameterSource("reason", "Chưa chấm được tự động (bộ phân loại không trả lời). Báo cáo vẫn chờ admin xem.").addValue("id", reportId));
    }

    private long parse(Message message) {
        try {
            JsonNode node = json.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
            JsonNode id = node.path("reportId");
            if (!id.isIntegralNumber()) {
                throw new IllegalArgumentException("thiếu reportId");
            }
            return id.asLong();
        } catch (RuntimeException e) {
            throw new AmqpRejectAndDontRequeueException("Việc report.triage sai nội dung: " + e.getMessage(), e);
        }
    }
}

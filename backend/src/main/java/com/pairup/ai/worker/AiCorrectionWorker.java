package com.pairup.ai.worker;

import com.pairup.ai.correction.CorrectionParser;
import com.pairup.ai.correction.CorrectionParser.Correction;
import com.pairup.ai.correction.CorrectionParser.InvalidCorrectionException;
import com.pairup.ai.guard.PromptGuard;
import com.pairup.ai.llm.CorrectionReply;
import com.pairup.ai.llm.CorrectionRequest;
import com.pairup.ai.llm.LlmClient;
import com.pairup.ai.realtime.AiEventPublisher;
import com.pairup.ai.scoring.ScoreCalculator;
import com.pairup.ai.scoring.ScoreRules;
import com.pairup.messaging.Queues;
import com.pairup.messaging.WorkRetry;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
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
 * Worker sửa lỗi: lấy một việc từ hàng đợi ai.correction (xếp CÙNG LÚC với ai.chat khi người học nói xong một lượt), nhờ AI kiểm lỗi ngữ pháp của câu đã lưu và ghi
 * thẻ sửa lỗi vào {@code ai_turn.correction} ({@code {has_error, error_count, error_type, corrected, explanation_vi, confidence}}). Thẻ này là đầu vào của điểm ngữ pháp
 * (xem {@code ScoreCalculator}) và của danh sách "lỗi cần sửa" trong bản nhận xét.
 *
 * Nội dung việc (JSON): {@code {"sessionId": "<uuid>", "turnIndex": 3}}. Lời người học lấy từ ai_turn (đã lưu từ lúc nói), qua {@link PromptGuard} trước khi đưa cho mô hình.
 *
 * Gửi cho app: buổi chọn {@code correctionMode = IMMEDIATE} thì ngay khi có thẻ CÓ LỖI và AI đủ chắc (confidence &gt;= {@code pairup.ai.score.min-error-confidence}, cùng ngưỡng
 * mà điểm ngữ pháp dùng, để app không hiện sửa lỗi mà điểm không tính) worker đẩy sự kiện CORRECTION. Chế độ END thì không đẩy, thẻ vẫn được ghi cho điểm và nhận xét cuối buổi.
 *
 * AI trả sai định dạng: gọi lại một lần, vẫn sai thì lượt đó không có thẻ (correction_status = FAILED, coi như không biết có lỗi hay không: KHÔNG trừ điểm). Lỗi hệ thống
 * (AI sập) được {@link WorkRetry} thử lại; hết lần thì việc vào thư chết và lượt cũng FAILED. Ghi lặp lại an toàn: câu UPDATE có điều kiện {@code correction_status = 'PENDING'}.
 * Worker nhận xét cuối buổi chờ các lượt còn PENDING xong rồi mới chấm (xem {@code AiFeedbackWorker}).
 */
@Component
public class AiCorrectionWorker {

    private static final Logger log = LoggerFactory.getLogger(AiCorrectionWorker.class);
    /** Gọi AI tối đa bấy nhiêu lần khi câu trả lời sai định dạng (lần đầu và một lần gọi lại). */
    private static final int ATTEMPTS = 2;
    /** Câu ngắn hơn bấy nhiêu từ không được kiểm lỗi (correction.v1: không có lỗi, độ tin cậy 0,9). */
    static final int SHORTEST_CHECKED = 3;

    private final NamedParameterJdbcTemplate jdbc;
    private final LlmClient llm;
    private final CorrectionParser parser;
    private final PromptGuard guard;
    private final ScoreRules rules;
    private final JsonMapper json;
    private final WorkRetry retry;
    private final AiEventPublisher events;

    public AiCorrectionWorker(NamedParameterJdbcTemplate jdbc, LlmClient llm, CorrectionParser parser, PromptGuard guard, ScoreRules rules,
                              JsonMapper json, WorkRetry retry, AiEventPublisher events) {
        this.jdbc = jdbc;
        this.llm = llm;
        this.parser = parser;
        this.guard = guard;
        this.rules = rules;
        this.json = json;
        this.retry = retry;
        this.events = events;
    }

    private record Job(UUID sessionId, int turnIndex) {
    }

    private record Turn(Long userId, boolean sessionDeleted, String correctionMode, String level, String learnerText, String correctionStatus) {
    }

    @RabbitListener(queues = Queues.AI_CORRECTION)
    public void onMessage(Message message) {
        Job job = parse(message);
        try {
            retry.run("ai.correction " + job.sessionId() + "#" + job.turnIndex(), () -> process(job));
        } catch (AmqpRejectAndDontRequeueException e) {
            markFailed(job);
            throw e;
        }
    }

    private void process(Job job) {
        Turn turn = loadTurn(job);
        if (turn == null) {
            throw new AmqpRejectAndDontRequeueException("Lượt " + job.sessionId() + "#" + job.turnIndex() + " không tồn tại");
        }
        if (turn.sessionDeleted() || turn.learnerText() == null) {
            log.debug("Lượt {}#{} thuộc buổi đã xóa, bỏ qua", job.sessionId(), job.turnIndex());
            return;
        }
        if (!"PENDING".equals(turn.correctionStatus())) {
            log.debug("Lượt {}#{} đã kiểm lỗi ({}), bỏ qua (tin trùng)", job.sessionId(), job.turnIndex(), turn.correctionStatus());
            return;
        }
        if (ScoreCalculator.wordsOf(turn.learnerText()).size() < SHORTEST_CHECKED) {
            // correction.v1 dặn: câu dưới 3 từ thì không có lỗi (độ tin cậy 0,9). Trả đúng kết quả đó mà KHÔNG gọi AI: câu ngắn ("Yes, please.") rất hay gặp nên tiết kiệm đáng kể hạn mức gọi.
            setStatus(job, "DONE", json.writeValueAsString(new Correction(false, 0, null, null, null, 0.9).toMap()));
            return;
        }
        PromptGuard.Guarded guarded = guard.check(turn.learnerText());
        if (guarded.suspicious()) {
            log.warn("Nghi chèn lệnh trong lượt {}#{} (kiểm lỗi)", job.sessionId(), job.turnIndex());
        }
        Correction correction = ask(job, turn, guarded);
        if (correction == null) {
            // AI trả sai định dạng hai lần: không có thẻ, không trừ điểm
            setStatus(job, "FAILED", null);
            return;
        }
        boolean written = setStatus(job, "DONE", json.writeValueAsString(correction.toMap()));
        if (written && "IMMEDIATE".equals(turn.correctionMode()) && correction.hasError() && correction.confidence() >= rules.minErrorConfidence()) {
            events.correction(turn.userId(), job.sessionId(), job.turnIndex(), turn.learnerText(), correction.corrected(), correction.explanationVi(), correction.errorType());
        }
    }

    /** Hỏi AI; null nếu AI trả sai định dạng cả {@value #ATTEMPTS} lần. Lỗi hệ thống được ném ra để thử lại cả việc. */
    private Correction ask(Job job, Turn turn, PromptGuard.Guarded guarded) {
        CorrectionRequest request = new CorrectionRequest(job.sessionId(), job.turnIndex(), turn.level(), previousLine(job),
                guarded.text().isBlank() ? "..." : guarded.text(), guarded.suspicious());
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            CorrectionReply reply = llm.correct(request);
            try {
                return parser.parse(reply.json());
            } catch (InvalidCorrectionException e) {
                log.warn("Thẻ sửa lỗi của AI sai định dạng (lượt {}#{}, lần {}/{}): {}", job.sessionId(), job.turnIndex(), attempt, ATTEMPTS, e.getMessage());
            }
        }
        return null;
    }

    /**
     * Câu liền trước của gia sư (để hiểu người học đang trả lời gì): lời đáp của lượt gần nhất trước lượt này, hoặc câu mở đầu của kịch bản nếu chưa có lời đáp nào.
     */
    private String previousLine(Job job) {
        return jdbc.query("""
                SELECT COALESCE((SELECT p.ai_reply FROM ai_turn p WHERE p.session_id = s.id AND p.turn_index < :turn AND p.ai_reply IS NOT NULL
                                  ORDER BY p.turn_index DESC LIMIT 1), COALESCE(s.opening_line, sc.opening_line)) AS line
                  FROM ai_session s JOIN scenario sc ON sc.id = s.scenario_id WHERE s.id = :id""",
                new MapSqlParameterSource("id", job.sessionId()).addValue("turn", job.turnIndex()), (rs, i) -> rs.getString("line"))
                .stream().findFirst().orElse("");
    }

    /** Đặt trạng thái kiểm lỗi (và thẻ nếu có) cho lượt còn PENDING. Trả true nếu chính câu lệnh này đổi được. */
    private boolean setStatus(Job job, String status, String cardJson) {
        return jdbc.update("""
                UPDATE ai_turn SET correction_status = :status, correction = CAST(:card AS jsonb)
                 WHERE session_id = :sessionId AND turn_index = :turnIndex AND correction_status = 'PENDING' AND learner_text IS NOT NULL""",
                new MapSqlParameterSource("sessionId", job.sessionId()).addValue("turnIndex", job.turnIndex()).addValue("status", status).addValue("card", cardJson)) > 0;
    }

    /** Hết số lần thử: đánh dấu FAILED để worker nhận xét không chờ mãi. Không bao giờ ném lỗi: việc đang vào thư chết rồi. */
    private void markFailed(Job job) {
        try {
            setStatus(job, "FAILED", null);
        } catch (RuntimeException e) {
            log.warn("Không đánh dấu được lượt {}#{} là kiểm lỗi FAILED: {}", job.sessionId(), job.turnIndex(), e.toString());
        }
    }

    private Turn loadTurn(Job job) {
        return jdbc.query("""
                SELECT s.user_id, s.deleted_at, s.correction_mode, s.user_level_at_start, t.learner_text, t.correction_status
                  FROM ai_turn t JOIN ai_session s ON s.id = t.session_id
                 WHERE t.session_id = :sessionId AND t.turn_index = :turnIndex""",
                new MapSqlParameterSource("sessionId", job.sessionId()).addValue("turnIndex", job.turnIndex()),
                (rs, i) -> new Turn(rs.getLong("user_id"), rs.getTimestamp("deleted_at") != null, rs.getString("correction_mode"),
                        rs.getString("user_level_at_start"), rs.getString("learner_text"), rs.getString("correction_status")))
                .stream().findFirst().orElse(null);
    }

    private Job parse(Message message) {
        try {
            JsonNode node = json.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
            UUID sessionId = UUID.fromString(node.path("sessionId").asString(""));
            JsonNode turn = node.path("turnIndex");
            if (!turn.isInt() || turn.asInt() < 0) {
                throw new IllegalArgumentException("turnIndex phải là số nguyên không âm");
            }
            return new Job(sessionId, turn.asInt());
        } catch (RuntimeException e) {
            throw new AmqpRejectAndDontRequeueException("Nội dung việc ai.correction không hợp lệ: " + e.getMessage(), e);
        }
    }
}

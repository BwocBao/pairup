package com.pairup.ai.worker;

import com.pairup.ai.llm.AssessReply;
import com.pairup.ai.llm.AssessRequest;
import com.pairup.ai.llm.LlmClient;
import com.pairup.ai.scoring.Assessment;
import com.pairup.ai.scoring.AssessmentParser;
import com.pairup.ai.scoring.AssessmentParser.InvalidAssessmentException;
import com.pairup.ai.scoring.ScoreCalculator;
import com.pairup.ai.scoring.ScoreRules;
import com.pairup.messaging.Queues;
import com.pairup.messaging.WorkRetry;
import com.pairup.progress.service.LevelUpService;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
 * Worker nhận xét cuối buổi: lấy một việc từ hàng đợi ai.feedback (do {@code POST /api/ai/sessions/{id}/end} xếp vào), chấm điểm và ghi {@code ai_feedback}.
 *
 * Nội dung việc (JSON): {@code {"sessionId": "<uuid>"}}.
 *
 * <b>Các bước.</b> (1) Buổi phải tồn tại, chưa xóa, đã ENDED (buổi ABANDONED không có nhận xét; buổi đã xóa bỏ qua im lặng). (2) Đã có nhận xét thì dừng
 * (tin trùng). (3) Đọc các lượt. Chưa đủ dữ liệu (ít lượt, ít từ) thì ghi INSUFFICIENT, KHÔNG gọi AI. (4) Nhờ AI nhận xét; câu trả lời được kiểm tra, sai định dạng
 * thì gọi lại MỘT lần, vẫn sai thì ghi FAILED ("chưa chấm được", không điểm). (5) Điểm do {@link ScoreCalculator} tính bằng công thức cố định, ghi OK.
 *
 * <b>Lỗi.</b> Việc hỏng vĩnh viễn (nội dung sai, buổi không tồn tại) vào thư chết ngay. Lỗi tạm thời (AI lỗi, CSDL chập chờn) được {@link WorkRetry} thử lại;
 * hết lần thì việc vào thư chết VÀ buổi được ghi FAILED, để app không chờ nhận xét mãi (người vận hành vẫn thấy việc trong thư chết).
 * Ghi lặp lại an toàn: khóa chính theo session_id và {@code ON CONFLICT DO NOTHING}.
 *
 * <b>Sau khi ghi nhận xét OK</b> gọi {@link LevelUpService#evaluate}: đủ điều kiện thì người dùng được tự nâng một trình độ (bước tự nâng, xem lớp đó).
 */
@Component
public class AiFeedbackWorker {

    private static final Logger log = LoggerFactory.getLogger(AiFeedbackWorker.class);
    /** Gọi AI tối đa bấy nhiêu lần khi câu trả lời sai định dạng (lần đầu và một lần gọi lại). */
    private static final int ASSESS_ATTEMPTS = 2;
    /** Số lỗi tối đa kể chi tiết trong bản nhận xét (số lỗi thật vẫn ghi đủ ở error_count). */
    private static final int MAX_LISTED_ERRORS = 30;

    private final NamedParameterJdbcTemplate jdbc;
    private final LlmClient llm;
    private final AssessmentParser parser;
    private final ScoreCalculator calculator;
    private final ScoreRules rules;
    private final JsonMapper json;
    private final WorkRetry retry;
    private final LevelUpService levelUp;

    public AiFeedbackWorker(NamedParameterJdbcTemplate jdbc, LlmClient llm, AssessmentParser parser, ScoreCalculator calculator,
                            ScoreRules rules, JsonMapper json, WorkRetry retry, LevelUpService levelUp) {
        this.jdbc = jdbc;
        this.llm = llm;
        this.parser = parser;
        this.calculator = calculator;
        this.rules = rules;
        this.json = json;
        this.retry = retry;
        this.levelUp = levelUp;
    }

    @RabbitListener(queues = Queues.AI_FEEDBACK)
    public void onMessage(Message message) {
        UUID sessionId = parse(message);
        try {
            retry.run("ai.feedback " + sessionId, () -> process(sessionId));
        } catch (AmqpRejectAndDontRequeueException e) {
            markFailed(sessionId);
            throw e;
        }
    }

    private void process(UUID sessionId) {
        SessionRow session = loadSession(sessionId);
        if (session == null) {
            throw new AmqpRejectAndDontRequeueException("Buổi luyện " + sessionId + " không tồn tại");
        }
        if (session.deleted()) {
            log.debug("Buổi {} đã xóa, bỏ qua nhận xét", sessionId);
            return;
        }
        if ("ABANDONED".equals(session.status())) {
            log.debug("Buổi {} tự đóng (bỏ quên), không có nhận xét", sessionId);
            return;
        }
        if (!"ENDED".equals(session.status())) {
            throw new AmqpRejectAndDontRequeueException("Buổi luyện " + sessionId + " chưa kết thúc (" + session.status() + ")");
        }
        String existing = feedbackStatus(sessionId);
        if (existing != null) {
            log.debug("Buổi {} đã có nhận xét, bỏ qua (tin trùng)", sessionId);
            if ("OK".equals(existing)) {
                // Lần trước có thể đã ghi nhận xét rồi mới lỗi ở bước đánh giá nâng trình độ; đánh giá lại là vô hại (không bao giờ nâng hai lần).
                levelUp.evaluate(session.userId(), sessionId);
            }
            return;
        }

        List<TurnRow> rows = loadTurns(sessionId);
        List<ScoreCalculator.Turn> turns = rows.stream().map(TurnRow::toTurn).toList();
        ScoreCalculator.Stats stats = calculator.stats(turns);
        if (!calculator.enoughData(stats)) {
            insert(sessionId, "INSUFFICIENT", null, null, null, stats.words(), null);
            return;
        }

        Assessed assessed = assess(session, rows);
        if (assessed == null) {
            insert(sessionId, "FAILED", null, null, null, stats.words(), null);
            return;
        }
        ScoreCalculator.Result result = calculator.score(turns, session.level(), assessed.assessment().vocabAppropriateness());
        insert(sessionId, "OK", result, assessed.assessment(), errorList(rows), stats.words(), assessed.promptVersion());
        // Buổi vừa có điểm: xem người dùng đã đủ điều kiện tự lên trình độ chưa. Lỗi ở đây được WorkRetry thử lại (nhận xét đã lưu, lần sau đi nhánh "đã có").
        levelUp.evaluate(session.userId(), sessionId);
    }

    /** Nhờ AI nhận xét; trả null nếu AI trả sai định dạng cả {@value #ASSESS_ATTEMPTS} lần. Lỗi hệ thống (AI sập, quá hạn) được ném ra để thử lại cả việc. */
    private Assessed assess(SessionRow session, List<TurnRow> rows) {
        AssessRequest request = new AssessRequest(session.id(), session.level(), session.title(),
                rows.stream().map(TurnRow::text).filter(t -> t != null && !t.isBlank()).toList());
        for (int attempt = 1; attempt <= ASSESS_ATTEMPTS; attempt++) {
            AssessReply reply = llm.assess(request);
            try {
                return new Assessed(parser.parse(reply.json()), reply.promptVersion());
            } catch (InvalidAssessmentException e) {
                log.warn("Nhận xét của AI sai định dạng (buổi {}, lần {}/{}): {}", session.id(), attempt, ASSESS_ATTEMPTS, e.getMessage());
            }
        }
        return null;
    }

    /** Danh sách lỗi chắc chắn để kể trong bản nhận xét: câu gốc, câu sửa, giải thích (lấy từ thẻ sửa lỗi của từng lượt, cùng tiêu chí với phép tính điểm). */
    private List<Map<String, Object>> errorList(List<TurnRow> rows) {
        List<Map<String, Object>> errors = new ArrayList<>();
        for (TurnRow r : rows) {
            ScoreCalculator.Turn t = r.toTurn();
            boolean unclear = t.sttConfidence() != null && t.sttConfidence() < rules.unclearThreshold();
            boolean confident = t.hasError() && t.correctionConfidence() != null && t.correctionConfidence() >= rules.minErrorConfidence();
            if (unclear || !confident || errors.size() >= MAX_LISTED_ERRORS) {
                continue;
            }
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("original", r.text());
            e.put("corrected", r.correction() == null ? null : r.correction().path("corrected").asString(null));
            e.put("explanation_vi", r.correction() == null ? null : r.correction().path("explanation_vi").asString(null));
            errors.add(e);
        }
        return errors;
    }

    /**
     * Ghi bản nhận xét. {@code FOR SHARE} khóa dòng buổi trong lúc ghi: nếu người dùng xóa buổi (xóa nội dung) đúng lúc này thì một trong hai chờ bên kia xong,
     * nên không có nội dung hội thoại nào "sống sót" trong nhận xét của buổi đã xóa. Buổi đã xóa thì câu lệnh không ghi gì.
     */
    private void insert(UUID sessionId, String status, ScoreCalculator.Result r, Assessment a, List<Map<String, Object>> errors, int words, String promptVersion) {
        String details = null;
        if (a != null) {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("new_words", a.newWords());
            d.put("strengths", a.strengths());
            d.put("suggestion", a.suggestion());
            d.put("errors", errors == null ? List.of() : errors);
            details = json.writeValueAsString(d);
        }
        MapSqlParameterSource p = new MapSqlParameterSource("id", sessionId).addValue("status", status)
                .addValue("total", r == null ? null : r.total()).addValue("grammar", r == null ? null : r.grammar())
                .addValue("vocab", r == null ? null : r.vocab()).addValue("fluency", r == null ? null : r.fluency())
                .addValue("pron", r == null ? null : r.pronunciation()).addValue("wpm", r == null ? null : r.wpm())
                .addValue("words", words).addValue("errors", r == null ? null : r.errorCount())
                .addValue("label", r == null ? null : r.label()).addValue("details", details)
                .addValue("scoreVersion", rules.scoreVersion()).addValue("promptVersion", promptVersion);
        jdbc.update("""
                INSERT INTO ai_feedback (session_id, status, score_total, score_grammar, score_vocab, score_fluency, score_pronunciation,
                                         wpm, word_count, error_count, label, details, score_version, prompt_version)
                SELECT s.id, :status, CAST(:total AS smallint), CAST(:grammar AS smallint), CAST(:vocab AS smallint), CAST(:fluency AS smallint),
                       CAST(:pron AS smallint), CAST(:wpm AS real), :words, CAST(:errors AS integer), CAST(:label AS varchar), CAST(:details AS jsonb),
                       :scoreVersion, CAST(:promptVersion AS varchar)
                  FROM ai_session s WHERE s.id = :id AND s.deleted_at IS NULL
                   FOR SHARE OF s
                ON CONFLICT (session_id) DO NOTHING""", p);
    }

    /** Sau khi hết lần thử: ghi FAILED để app thôi chờ (chỉ khi buổi còn sống và đã kết thúc; chưa có nhận xét). Không bao giờ ném lỗi: việc đang vào thư chết rồi. */
    private void markFailed(UUID sessionId) {
        try {
            jdbc.update("""
                    INSERT INTO ai_feedback (session_id, status, score_version)
                    SELECT s.id, 'FAILED', :scoreVersion FROM ai_session s
                     WHERE s.id = :id AND s.deleted_at IS NULL AND s.status = 'ENDED'
                    ON CONFLICT (session_id) DO NOTHING""",
                    new MapSqlParameterSource("id", sessionId).addValue("scoreVersion", rules.scoreVersion()));
        } catch (RuntimeException e) {
            log.warn("Không ghi được trạng thái FAILED cho buổi {}: {}", sessionId, e.toString());
        }
    }

    // ------------------------------------------------------------------ đọc dữ liệu

    private SessionRow loadSession(UUID id) {
        return jdbc.query("""
                SELECT s.id, s.user_id, s.status, s.deleted_at, s.user_level_at_start, sc.title
                  FROM ai_session s JOIN scenario sc ON sc.id = s.scenario_id WHERE s.id = :id""",
                new MapSqlParameterSource("id", id),
                (rs, i) -> new SessionRow(rs.getObject("id", UUID.class), rs.getLong("user_id"), rs.getString("status"), rs.getTimestamp("deleted_at") != null,
                        rs.getString("user_level_at_start"), rs.getString("title"))).stream().findFirst().orElse(null);
    }

    /** Trạng thái nhận xét đã có của buổi (OK, INSUFFICIENT, FAILED), hoặc null nếu chưa có. */
    private String feedbackStatus(UUID id) {
        return jdbc.query("SELECT status FROM ai_feedback WHERE session_id = :id", new MapSqlParameterSource("id", id),
                (rs, i) -> rs.getString("status")).stream().findFirst().orElse(null);
    }

    private List<TurnRow> loadTurns(UUID id) {
        return jdbc.query("""
                SELECT learner_text, stt_confidence, speaking_seconds, CAST(correction AS text) AS correction
                  FROM ai_turn WHERE session_id = :id AND learner_text IS NOT NULL ORDER BY turn_index""",
                new MapSqlParameterSource("id", id),
                (rs, i) -> {
                    float conf = rs.getFloat("stt_confidence");
                    Double confidence = rs.wasNull() ? null : Double.valueOf(Float.toString(conf));
                    float sec = rs.getFloat("speaking_seconds");
                    Double seconds = rs.wasNull() ? null : Double.valueOf(Float.toString(sec));
                    String c = rs.getString("correction");
                    return new TurnRow(rs.getString("learner_text"), confidence, seconds, c == null ? null : readQuietly(c));
                });
    }

    /** Thẻ sửa lỗi hỏng định dạng (do worker khác ghi sai) thì coi như không có thẻ, không làm hỏng cả việc chấm điểm. */
    private JsonNode readQuietly(String text) {
        try {
            return json.readTree(text);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Đọc và kiểm tra nội dung việc. Sai thì ném AmqpRejectAndDontRequeueException (vào thư chết ngay). */
    private UUID parse(Message message) {
        try {
            JsonNode node = json.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
            return UUID.fromString(node.path("sessionId").asString(""));
        } catch (RuntimeException e) {
            throw new AmqpRejectAndDontRequeueException("Nội dung việc ai.feedback không hợp lệ: " + e.getMessage(), e);
        }
    }

    private record SessionRow(UUID id, Long userId, String status, boolean deleted, String level, String title) {
    }

    private record Assessed(Assessment assessment, String promptVersion) {
    }

    private record TurnRow(String text, Double sttConfidence, Double speakingSeconds, JsonNode correction) {
        ScoreCalculator.Turn toTurn() {
            boolean hasError = correction != null && correction.path("has_error").asBoolean(false);
            int errorCount = correction == null ? 0 : correction.path("error_count").asInt(0);
            Double confidence = correction != null && correction.path("confidence").isNumber() ? correction.path("confidence").asDouble() : null;
            return new ScoreCalculator.Turn(text, sttConfidence, speakingSeconds, hasError, errorCount, confidence);
        }
    }
}

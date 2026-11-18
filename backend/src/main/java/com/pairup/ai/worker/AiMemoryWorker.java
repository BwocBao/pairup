package com.pairup.ai.worker;

import com.pairup.ai.guard.PromptGuard;
import com.pairup.ai.llm.LlmClient;
import com.pairup.ai.llm.MemoryReply;
import com.pairup.ai.llm.MemoryRequest;
import com.pairup.ai.memory.MemoryParser;
import com.pairup.ai.memory.MemoryParser.InvalidMemoryException;
import com.pairup.ai.memory.MemoryParser.Memory;
import com.pairup.ai.service.AiCallLog;
import com.pairup.messaging.Queues;
import com.pairup.messaging.WorkRetry;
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
import tools.jackson.databind.node.ObjectNode;

/**
 * Worker bộ nhớ gia sư ({@code memory.v1}): sau mỗi buổi có nhận xét OK, nhờ AI gộp bộ nhớ cũ với nhận xét và các lỗi của buổi đó rồi ghi {@code ai_memory}.
 * Việc nền, người dùng không chờ. Nội dung việc (JSON): {@code {"sessionId": "<uuid>"}}, do {@code AiFeedbackWorker} xếp (qua hộp thư đi) sau khi ghi nhận xét OK.
 *
 * <b>Bỏ qua im lặng</b> (không gọi AI): buổi đã xóa (nội dung đã bị xóa), buổi không có nhận xét OK (không có gì để học), người dùng đã TẮT "Cho AI nhớ buổi trước",
 * và buổi này đã được gộp rồi (tin trùng: {@code ai_memory.last_session_id}). Buổi không tồn tại thì vào thư chết.
 *
 * <b>Dữ liệu gửi AI:</b> bộ nhớ cũ, nhận xét của buổi (bỏ danh sách lỗi chi tiết) và tối đa {@value #MAX_CORRECTIONS} lỗi ngữ pháp (câu người học qua {@link PromptGuard}); tất cả là
 * dữ liệu JSON, lời dặn dặn bỏ qua mọi lệnh bên trong và cấm lưu thông tin cá nhân. Kết quả qua {@link MemoryParser} (kể cả loại bỏ email, số điện thoại); sai định dạng thì gọi lại
 * MỘT lần, vẫn sai thì GIỮ NGUYÊN bộ nhớ cũ (không phải lỗi hệ thống, không thử lại cả việc). Lỗi hệ thống (AI sập, CSDL) được {@link WorkRetry} thử lại, hết lần thì vào thư chết.
 */
@Component
public class AiMemoryWorker {

    private static final Logger log = LoggerFactory.getLogger(AiMemoryWorker.class);
    private static final int ATTEMPTS = 2;
    private static final int MAX_CORRECTIONS = 15;

    private final NamedParameterJdbcTemplate jdbc;
    private final LlmClient llm;
    private final MemoryParser parser;
    private final JsonMapper json;
    private final WorkRetry retry;
    private final PromptGuard guard;
    private final AiCallLog callLog;

    public AiMemoryWorker(NamedParameterJdbcTemplate jdbc, LlmClient llm, MemoryParser parser, JsonMapper json, WorkRetry retry, PromptGuard guard, AiCallLog callLog) {
        this.jdbc = jdbc;
        this.llm = llm;
        this.parser = parser;
        this.json = json;
        this.retry = retry;
        this.guard = guard;
        this.callLog = callLog;
    }

    /** Buổi và nhận xét của nó đọc từ CSDL. */
    private record Source(Long userId, boolean deleted, String feedbackStatus, String details) {
    }

    /** Bộ nhớ hiện có của người dùng. */
    private record Previous(String summary, String frequentErrors, String vocabToReview, String interests, UUID lastSessionId) {
    }

    @RabbitListener(queues = Queues.AI_MEMORY)
    public void onMessage(Message message) {
        UUID sessionId = parse(message);
        retry.run("ai.memory " + sessionId, () -> process(sessionId));
    }

    private void process(UUID sessionId) {
        Source source = loadSource(sessionId);
        if (source == null) {
            throw new AmqpRejectAndDontRequeueException("Buổi luyện " + sessionId + " không tồn tại");
        }
        if (source.deleted() || !"OK".equals(source.feedbackStatus()) || source.details() == null) {
            log.debug("Buổi {} đã xóa hoặc không có nhận xét OK, bỏ qua bộ nhớ", sessionId);
            return;
        }
        boolean enabled = Boolean.TRUE.equals(jdbc.queryForObject("SELECT COALESCE((SELECT ai_memory_enabled FROM user_preference WHERE user_id = :u), TRUE)",
                new MapSqlParameterSource("u", source.userId()), Boolean.class));
        if (!enabled) {
            log.debug("Người dùng {} đã tắt bộ nhớ gia sư, bỏ qua", source.userId());
            return;
        }
        Previous previous = loadPrevious(source.userId());
        if (previous != null && sessionId.equals(previous.lastSessionId())) {
            log.debug("Buổi {} đã được gộp vào bộ nhớ, bỏ qua (tin trùng)", sessionId);
            return;
        }

        JsonNode details = json.readTree(source.details());
        MemoryRequest request = new MemoryRequest(sessionId, previousJson(previous), feedbackJson(details), correctionsJson(details));
        Memory memory = ask(request);
        if (memory == null) {
            log.warn("AI trả bộ nhớ sai định dạng {} lần (buổi {}), giữ nguyên bộ nhớ cũ", ATTEMPTS, sessionId);
            return;
        }
        save(source.userId(), sessionId, memory);
    }

    /** Hỏi AI; null nếu AI trả sai định dạng cả {@value #ATTEMPTS} lần. Lỗi hệ thống được ném ra để thử lại cả việc. */
    private Memory ask(MemoryRequest request) {
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            long started = System.nanoTime();
            MemoryReply reply;
            try {
                reply = llm.memorize(request);
            } catch (RuntimeException e) {
                callLog.record("MEMORY", "ERROR", null, null, null, AiCallLog.since(started));
                throw e;                                       // lỗi hệ thống: để WorkRetry thử lại cả việc
            }
            int latency = AiCallLog.since(started);
            try {
                Memory memory = parser.parse(reply.json());
                callLog.record("MEMORY", "OK", reply.provider(), reply.model(), reply.promptVersion(), latency);
                return memory;
            } catch (InvalidMemoryException e) {
                callLog.record("MEMORY", "INVALID", reply.provider(), reply.model(), reply.promptVersion(), latency);
                log.warn("Bộ nhớ của AI không dùng được (buổi {}, lần {}/{}): {}", request.sessionId(), attempt, ATTEMPTS, e.getMessage());
            }
        }
        return null;
    }

    /** Ghi bộ nhớ mới; chỉ ghi nếu buổi này chưa được gộp (bản khác của worker có thể vừa gộp xong). */
    private void save(Long userId, UUID sessionId, Memory memory) {
        int written = jdbc.update("""
                INSERT INTO ai_memory (user_id, summary, frequent_errors, vocab_to_review, interests, updated_at, last_session_id)
                VALUES (:user, :summary, CAST(:errors AS jsonb), CAST(:vocab AS jsonb), CAST(:interests AS jsonb), now(), :session)
                ON CONFLICT (user_id) DO UPDATE SET summary = EXCLUDED.summary, frequent_errors = EXCLUDED.frequent_errors, vocab_to_review = EXCLUDED.vocab_to_review,
                       interests = EXCLUDED.interests, updated_at = now(), last_session_id = EXCLUDED.last_session_id
                 WHERE ai_memory.last_session_id IS DISTINCT FROM EXCLUDED.last_session_id""",
                new MapSqlParameterSource().addValue("user", userId).addValue("session", sessionId).addValue("summary", memory.summary())
                        .addValue("errors", json.writeValueAsString(memory.frequentErrors())).addValue("vocab", json.writeValueAsString(memory.vocabToReview()))
                        .addValue("interests", json.writeValueAsString(memory.interests())));
        log.debug("Bộ nhớ của người dùng {} {} sau buổi {}", userId, written > 0 ? "đã cập nhật" : "không đổi (đã gộp)", sessionId);
    }

    private Source loadSource(UUID sessionId) {
        return jdbc.query("""
                SELECT s.user_id, s.deleted_at IS NOT NULL AS deleted, f.status AS feedback_status, CAST(f.details AS text) AS details
                  FROM ai_session s LEFT JOIN ai_feedback f ON f.session_id = s.id WHERE s.id = :id""",
                new MapSqlParameterSource("id", sessionId),
                (rs, i) -> new Source(rs.getLong("user_id"), rs.getBoolean("deleted"), rs.getString("feedback_status"), rs.getString("details")))
                .stream().findFirst().orElse(null);
    }

    private Previous loadPrevious(Long userId) {
        return jdbc.query("""
                SELECT summary, CAST(frequent_errors AS text) AS fe, CAST(vocab_to_review AS text) AS vr, CAST(interests AS text) AS it, last_session_id
                  FROM ai_memory WHERE user_id = :u""", new MapSqlParameterSource("u", userId),
                (rs, i) -> new Previous(rs.getString("summary"), rs.getString("fe"), rs.getString("vr"), rs.getString("it"), rs.getObject("last_session_id", UUID.class)))
                .stream().findFirst().orElse(null);
    }

    /** Bộ nhớ cũ dạng JSON của {@code memory.v1}; rỗng nếu chưa có. */
    private String previousJson(Previous previous) {
        if (previous == null || previous.summary() == null) {
            return "";
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("summary", previous.summary());
        m.put("frequent_errors", json.readTree(previous.frequentErrors() == null ? "[]" : previous.frequentErrors()));
        m.put("vocab_to_review", json.readTree(previous.vocabToReview() == null ? "[]" : previous.vocabToReview()));
        m.put("interests", json.readTree(previous.interests() == null ? "[]" : previous.interests()));
        return json.writeValueAsString(m);
    }

    /** Nhận xét của buổi, bỏ danh sách lỗi chi tiết (đã gửi riêng, qua PromptGuard). */
    private String feedbackJson(JsonNode details) {
        ObjectNode copy = (ObjectNode) details.deepCopy();
        copy.remove("errors");
        return json.writeValueAsString(copy);
    }

    /** Tối đa {@value #MAX_CORRECTIONS} lỗi ngữ pháp của buổi: câu người học (đã làm sạch), câu đã sửa, giải thích. */
    private String correctionsJson(JsonNode details) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (JsonNode e : details.path("errors")) {
            if (out.size() == MAX_CORRECTIONS) {
                break;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("original", guard.check(e.path("original").asString("")).text());
            m.put("corrected", e.path("corrected").asString(null));
            m.put("explanation_vi", e.path("explanation_vi").asString(null));
            out.add(m);
        }
        return json.writeValueAsString(out);
    }

    /** Đọc và kiểm tra nội dung việc. Sai thì ném AmqpRejectAndDontRequeueException (vào thư chết ngay). */
    private UUID parse(Message message) {
        try {
            JsonNode node = json.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
            return UUID.fromString(node.path("sessionId").asString(""));
        } catch (RuntimeException e) {
            throw new AmqpRejectAndDontRequeueException("Nội dung việc ai.memory không hợp lệ: " + e.getMessage(), e);
        }
    }
}

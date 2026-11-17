package com.pairup.ai.worker;

import com.pairup.ai.guard.PromptGuard;
import com.pairup.ai.llm.ChatContext;
import com.pairup.ai.llm.ChatMessage;
import com.pairup.ai.llm.ChatRequest;
import com.pairup.ai.llm.LlmClient;
import com.pairup.ai.llm.LlmReply;
import com.pairup.ai.realtime.AiEventPublisher;
import com.pairup.messaging.Queues;
import com.pairup.messaging.WorkRetry;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Worker hội thoại: lấy một việc từ hàng đợi ai.chat, nhờ {@link LlmClient} sinh lời đáp cho lượt nói ĐÃ LƯU trong ai_turn, ghi lời đáp vào đó rồi đẩy
 * từng câu về app ({@link AiEventPublisher}).
 *
 * Nội dung việc (JSON): {@code {"sessionId": "<uuid>", "turnIndex": 3}}. Lời người học KHÔNG nằm trong việc: {@code AiConversationService.say} đã lưu nó
 * vào ai_turn (reply_status = PENDING) trước khi xếp việc, nên lời người học không mất dù AI lỗi và việc nhỏ gọn.
 *
 * Xử lý lặp lại an toàn (RabbitMQ giao "ít nhất một lần", có thể trùng): chỉ làm khi lượt còn PENDING (kiểm tra TRƯỚC khi gọi LLM, đỡ tốn một lần gọi),
 * và ghi bằng câu UPDATE có điều kiện {@code reply_status = 'PENDING'}: hai bản worker cùng xử lý một việc thì chỉ một bên ghi được và chỉ bên đó đẩy sự kiện.
 *
 * Lỗi: việc hỏng vĩnh viễn (JSON sai, lượt không tồn tại) chuyển thẳng sang ai.chat.dlq, không thử lại vô ích. Buổi đã bị xóa (không còn lời người học) thì bỏ qua im lặng.
 * Lỗi tạm thời (LLM lỗi, CSDL chập chờn) được {@link WorkRetry} thử lại (mặc định 3 lần, nghỉ lùi dần). Hết lần: việc vào thư chết, lượt được đánh dấu FAILED
 * (để người học nói tiếp được) và app nhận sự kiện ERROR (AI_UNAVAILABLE).
 * Ack: bộ nhận tin chỉ xác nhận SAU KHI hàm này chạy xong không lỗi; server sập giữa chừng thì RabbitMQ giao lại việc.
 */
@Component
public class AiChatWorker {

    private static final Logger log = LoggerFactory.getLogger(AiChatWorker.class);

    private final NamedParameterJdbcTemplate jdbc;
    private final LlmClient llm;
    private final JsonMapper json;
    private final WorkRetry retry;
    private final AiEventPublisher events;
    private final PromptGuard guard;
    private final int maxHistoryTurns;

    public AiChatWorker(NamedParameterJdbcTemplate jdbc, LlmClient llm, JsonMapper json, WorkRetry retry, AiEventPublisher events, PromptGuard guard,
                        @Value("${pairup.ai.max-history-turns:10}") int maxHistoryTurns) {
        this.jdbc = jdbc;
        this.llm = llm;
        this.json = json;
        this.retry = retry;
        this.events = events;
        this.guard = guard;
        this.maxHistoryTurns = Math.max(0, maxHistoryTurns);
    }

    /** Một việc đã đọc xong: lượt cần đáp. */
    private record Job(UUID sessionId, int turnIndex) {
    }

    /** Lượt nói đọc từ CSDL: người nói, buổi đã xóa chưa, lời người học (null nếu đã bị xóa) và trạng thái đáp. */
    private record Turn(Long userId, boolean sessionDeleted, String learnerText, String replyStatus) {
    }

    @RabbitListener(queues = Queues.AI_CHAT)
    public void onMessage(Message message) {
        Job job = parse(message);
        try {
            retry.run("ai.chat " + job.sessionId() + "#" + job.turnIndex(), () -> process(job));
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
            // Người dùng đã xóa buổi (lời nói bị xóa): không còn gì để đáp, không tốn một lần gọi LLM.
            log.debug("Lượt {}#{} thuộc buổi đã xóa, bỏ qua", job.sessionId(), job.turnIndex());
            return;
        }
        if (!"PENDING".equals(turn.replyStatus())) {
            log.debug("Lượt {}#{} đã xử lý ({}), bỏ qua (tin trùng)", job.sessionId(), job.turnIndex(), turn.replyStatus());
            return;
        }
        // Lời người học là DỮ LIỆU, không phải lệnh: làm sạch nhãn vai trò và gắn cờ nghi chèn lệnh trước khi đưa cho mô hình (bản ghi trong ai_turn giữ nguyên lời gốc).
        PromptGuard.Guarded guarded = guard.check(turn.learnerText());
        if (guarded.suspicious()) {
            log.warn("Nghi chèn lệnh trong lượt {}#{} (hội thoại)", job.sessionId(), job.turnIndex());
        }
        LlmReply reply = llm.reply(new ChatRequest(job.sessionId(), job.turnIndex(), guarded.text().isBlank() ? "..." : guarded.text(), guarded.suspicious(),
                loadContext(job), loadHistory(job)));
        int written = jdbc.update("""
                UPDATE ai_turn SET ai_reply = :reply, provider = :provider, model_name = :model, ttft_ms = :ttft, latency_ms = :latency,
                                   tokens_in = :tokensIn, tokens_out = :tokensOut, prompt_version = :promptVersion, reply_status = 'DONE'
                 WHERE session_id = :sessionId AND turn_index = :turnIndex AND reply_status = 'PENDING' AND learner_text IS NOT NULL""",
                new MapSqlParameterSource().addValue("sessionId", job.sessionId()).addValue("turnIndex", job.turnIndex())
                        .addValue("reply", reply.text()).addValue("provider", reply.provider()).addValue("model", reply.model())
                        .addValue("ttft", reply.ttftMs()).addValue("latency", reply.latencyMs())
                        .addValue("tokensIn", reply.tokensIn()).addValue("tokensOut", reply.tokensOut()).addValue("promptVersion", reply.promptVersion()));
        if (written == 0) {
            log.debug("Lượt {}#{} đã được bản khác đáp trước (hoặc buổi vừa bị xóa), không đẩy lại", job.sessionId(), job.turnIndex());
            return;
        }
        events.reply(turn.userId(), job.sessionId(), job.turnIndex(), reply.text());
    }

    /**
     * Hết số lần thử: đánh dấu lượt FAILED (người học nói tiếp được) rồi báo app. Không bao giờ ném lỗi: việc đang vào thư chết rồi.
     * Chỉ báo khi chính câu lệnh này đổi được trạng thái (lượt còn PENDING), nên không báo lỗi cho lượt đã có lời đáp.
     */
    private void markFailed(Job job) {
        try {
            List<Long> users = jdbc.query("""
                    UPDATE ai_turn t SET reply_status = 'FAILED' FROM ai_session s
                     WHERE s.id = t.session_id AND t.session_id = :sessionId AND t.turn_index = :turnIndex AND t.reply_status = 'PENDING'
                    RETURNING s.user_id""",
                    new MapSqlParameterSource("sessionId", job.sessionId()).addValue("turnIndex", job.turnIndex()),
                    (rs, i) -> rs.getLong("user_id"));
            for (Long userId : users) {
                events.error(userId, job.sessionId(), job.turnIndex(), "AI_UNAVAILABLE", "Gia sư AI đang bận, bạn nói lại giúp mình nhé");
            }
        } catch (RuntimeException e) {
            log.warn("Không đánh dấu được lượt {}#{} là FAILED: {}", job.sessionId(), job.turnIndex(), e.toString());
        }
    }

    /** Kịch bản và trình độ của buổi (vai gia sư, bối cảnh, mục tiêu, câu mở đầu) để dựng lời dặn. */
    private ChatContext loadContext(Job job) {
        return jdbc.query("""
                SELECT s.user_level_at_start, s.correction_mode, sc.title, sc.role, sc.setting, sc.learner_goal, sc.opening_line
                  FROM ai_session s JOIN scenario sc ON sc.id = s.scenario_id WHERE s.id = :id""",
                new MapSqlParameterSource("id", job.sessionId()),
                (rs, i) -> new ChatContext(rs.getString("user_level_at_start"), rs.getString("title"), rs.getString("role"),
                        rs.getString("setting"), rs.getString("learner_goal"), rs.getString("opening_line"), rs.getString("correction_mode")))
                .stream().findFirst().orElse(null);
    }

    /**
     * Các lượt TRƯỚC lượt này (tối đa {@code pairup.ai.max-history-turns} lượt gần nhất), cũ đến mới: lời người học (đã qua PromptGuard, bỏ câu rỗng) rồi lời gia sư đã đáp
     * nếu có. Lượt bị hủy hoặc hỏng không có lời đáp thì chỉ có lời người học.
     */
    private List<ChatMessage> loadHistory(Job job) {
        if (maxHistoryTurns == 0) {
            return List.of();
        }
        List<String[]> rows = new ArrayList<>(jdbc.query("""
                SELECT learner_text, ai_reply FROM ai_turn
                 WHERE session_id = :id AND turn_index < :turn AND learner_text IS NOT NULL
                 ORDER BY turn_index DESC LIMIT :n""",
                new MapSqlParameterSource("id", job.sessionId()).addValue("turn", job.turnIndex()).addValue("n", maxHistoryTurns),
                (rs, i) -> new String[] {rs.getString("learner_text"), rs.getString("ai_reply")}));
        Collections.reverse(rows);
        List<ChatMessage> history = new ArrayList<>();
        for (String[] row : rows) {
            String said = guard.check(row[0]).text();
            if (!said.isBlank()) {
                history.add(new ChatMessage(true, said));
                if (row[1] != null && !row[1].isBlank()) {
                    history.add(new ChatMessage(false, row[1]));
                }
            }
        }
        return history;
    }

    private Turn loadTurn(Job job) {
        return jdbc.query("""
                SELECT s.user_id, s.deleted_at, t.learner_text, t.reply_status
                  FROM ai_turn t JOIN ai_session s ON s.id = t.session_id
                 WHERE t.session_id = :sessionId AND t.turn_index = :turnIndex""",
                new MapSqlParameterSource("sessionId", job.sessionId()).addValue("turnIndex", job.turnIndex()),
                (rs, i) -> new Turn(rs.getLong("user_id"), rs.getTimestamp("deleted_at") != null, rs.getString("learner_text"), rs.getString("reply_status")))
                .stream().findFirst().orElse(null);
    }

    /** Đọc và kiểm tra nội dung việc. Sai thì ném AmqpRejectAndDontRequeueException (vào thư chết ngay). */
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
            throw new AmqpRejectAndDontRequeueException("Nội dung việc ai.chat không hợp lệ: " + e.getMessage(), e);
        }
    }
}

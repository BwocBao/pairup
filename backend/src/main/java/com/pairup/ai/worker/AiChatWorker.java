package com.pairup.ai.worker;

import com.pairup.ai.guard.PromptGuard;
import com.pairup.ai.llm.ChatContext;
import com.pairup.ai.llm.ChatMessage;
import com.pairup.ai.llm.ChatRequest;
import com.pairup.ai.llm.LlmClient;
import com.pairup.ai.llm.LlmReply;
import com.pairup.ai.realtime.AiEventPublisher;
import com.pairup.ai.realtime.SentenceStream;
import com.pairup.ai.realtime.SentenceStream.StreamAbortedException;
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
 * Worker hội thoại: lấy một việc từ hàng đợi ai.chat, nhờ {@link LlmClient} sinh lời đáp cho lượt nói ĐÃ LƯU trong ai_turn và đẩy từng câu về app ({@link AiEventPublisher})
 * NGAY KHI mô hình viết xong câu đó (truyền luồng, {@link SentenceStream}); hết lời đáp thì ghi vào ai_turn rồi gửi REPLY_END kèm toàn văn.
 *
 * Nội dung việc (JSON): {@code {"sessionId": "<uuid>", "turnIndex": 3}}. Lời người học KHÔNG nằm trong việc: {@code AiConversationService.say} đã lưu nó
 * vào ai_turn (reply_status = PENDING) trước khi xếp việc, nên lời người học không mất dù AI lỗi và việc nhỏ gọn.
 *
 * Xử lý lặp lại an toàn (RabbitMQ giao "ít nhất một lần", có thể trùng): chỉ làm khi lượt còn PENDING (kiểm tra TRƯỚC khi gọi LLM, đỡ tốn một lần gọi),
 * và ghi bằng câu UPDATE có điều kiện {@code reply_status = 'PENDING'}: hai bản worker cùng xử lý một việc thì chỉ một bên ghi được và chỉ bên đó đẩy sự kiện.
 *
 * Lỗi: việc hỏng vĩnh viễn (JSON sai, lượt không tồn tại) chuyển thẳng sang ai.chat.dlq, không thử lại vô ích. Buổi đã bị xóa (không còn lời người học) thì bỏ qua im lặng.
 * Lỗi tạm thời (LLM lỗi, CSDL chập chờn) được {@link WorkRetry} thử lại (lịch ngắn vì người học đang chờ: mặc định 3 lần, nghỉ 1 và 2 giây). Hết lần: việc vào thư chết, lượt được đánh dấu FAILED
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
            retry.runInteractive("ai.chat " + job.sessionId() + "#" + job.turnIndex(), () -> process(job));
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
        ChatRequest request = new ChatRequest(job.sessionId(), job.turnIndex(), guarded.text().isBlank() ? "..." : guarded.text(), guarded.suspicious(),
                loadContext(job), loadHistory(job));
        // TRUYỀN LUỒNG: mỗi câu được phát tới app ngay khi mô hình viết xong câu đó (không chờ cả lời đáp). Trước mỗi câu kiểm tra lượt còn PENDING: người học bấm Ngắt
        // (CANCELLED) thì dừng đọc luồng và bỏ phần còn lại. Chỉ thử lại cả việc khi CHƯA phát câu nào (thử lại sau khi đã phát sẽ phát trùng).
        SentenceStream stream = new SentenceStream((index, text) -> events.sentence(turn.userId(), job.sessionId(), job.turnIndex(), index, text),
                () -> stillPending(job));
        LlmReply reply;
        try {
            reply = llm.replyStream(request, stream::accept);
        } catch (StreamAbortedException e) {
            log.debug("Lượt {}#{} đã bị ngắt giữa lúc gia sư đang nói, bỏ phần còn lại", job.sessionId(), job.turnIndex());
            return;
        } catch (RuntimeException e) {
            if (stream.sentCount() == 0) {
                throw e;
            }
            // Luồng đứt SAU khi đã phát vài câu: giữ phần đã phát làm lời đáp (đã tới tai người học) thay vì thử lại và phát trùng.
            log.warn("Luồng lời đáp lượt {}#{} đứt sau {} câu, giữ phần đã phát: {}", job.sessionId(), job.turnIndex(), stream.sentCount(), e.toString());
            if (store(job, new LlmReply(stream.sentText(), null, null, 0, 0, 0, 0, null))) {
                events.replyEnd(turn.userId(), job.sessionId(), job.turnIndex(), stream.sentText(), stream.sentCount());
            }
            return;
        }
        if (!store(job, reply)) {
            log.debug("Lượt {}#{} đã được bản khác đáp trước, bị ngắt (hoặc buổi vừa bị xóa), không phát nốt", job.sessionId(), job.turnIndex());
            return;
        }
        stream.finish(reply.text());
        events.replyEnd(turn.userId(), job.sessionId(), job.turnIndex(), reply.text(), stream.sentCount());
    }

    /** Ghi lời đáp bằng câu UPDATE có điều kiện (lượt còn PENDING); true nếu chính câu lệnh này ghi được. */
    private boolean store(Job job, LlmReply reply) {
        return jdbc.update("""
                UPDATE ai_turn SET ai_reply = :reply, provider = :provider, model_name = :model, ttft_ms = :ttft, latency_ms = :latency,
                                   tokens_in = :tokensIn, tokens_out = :tokensOut, prompt_version = :promptVersion, reply_status = 'DONE'
                 WHERE session_id = :sessionId AND turn_index = :turnIndex AND reply_status = 'PENDING' AND learner_text IS NOT NULL""",
                new MapSqlParameterSource().addValue("sessionId", job.sessionId()).addValue("turnIndex", job.turnIndex())
                        .addValue("reply", reply.text()).addValue("provider", reply.provider()).addValue("model", reply.model())
                        .addValue("ttft", reply.ttftMs()).addValue("latency", reply.latencyMs())
                        .addValue("tokensIn", reply.tokensIn()).addValue("tokensOut", reply.tokensOut()).addValue("promptVersion", reply.promptVersion())) > 0;
    }

    /** Lượt còn chờ lời đáp (chưa bị ngắt, chưa hỏng, chưa có bản khác đáp, buổi chưa xóa). */
    private boolean stillPending(Job job) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM ai_turn WHERE session_id = :sessionId AND turn_index = :turnIndex AND reply_status = 'PENDING' AND learner_text IS NOT NULL)""",
                new MapSqlParameterSource("sessionId", job.sessionId()).addValue("turnIndex", job.turnIndex()), Boolean.class));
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

    /**
     * Kịch bản và trình độ của buổi (vai gia sư, bối cảnh, mục tiêu, câu mở đầu) để dựng lời dặn, cùng bộ nhớ gia sư về người học (memory.v1) NẾU người học còn bật
     * "Cho AI nhớ buổi trước"; tắt thì không đưa bộ nhớ vào lời dặn (dù dữ liệu cũ còn).
     */
    private ChatContext loadContext(Job job) {
        return jdbc.query("""
                SELECT s.user_level_at_start, s.correction_mode, sc.title, sc.role, sc.setting, sc.learner_goal, sc.opening_line,
                       s.resumed_from_id IS NOT NULL AS resumed,
                       CASE WHEN COALESCE(p.ai_memory_enabled, TRUE) THEN m.summary END AS memory_summary
                  FROM ai_session s JOIN scenario sc ON sc.id = s.scenario_id
                       LEFT JOIN ai_memory m ON m.user_id = s.user_id LEFT JOIN user_preference p ON p.user_id = s.user_id
                 WHERE s.id = :id""",
                new MapSqlParameterSource("id", job.sessionId()),
                (rs, i) -> new ChatContext(rs.getString("user_level_at_start"), rs.getString("title"), rs.getString("role"),
                        rs.getString("setting"), rs.getString("learner_goal"),
                        // buổi TIẾP TỤC không mở đầu bằng câu của kịch bản: lịch sử (các lượt cuối của buổi cũ) đã là phần đầu của hội thoại
                        rs.getBoolean("resumed") ? null : rs.getString("opening_line"), rs.getString("correction_mode"),
                        rs.getString("memory_summary")))
                .stream().findFirst().orElse(null);
    }

    /**
     * Các lượt TRƯỚC lượt này (tối đa {@code pairup.ai.max-history-turns} lượt gần nhất; buổi tiếp tục buổi cũ thì lấy thêm lượt cuối của buổi cũ cho đủ), cũ đến mới: lời người học (đã qua PromptGuard, bỏ câu rỗng) rồi lời gia sư đã đáp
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
        // Buổi TIẾP TỤC buổi cũ: chưa đủ lượt thì lấy thêm các lượt cuối của buổi cũ (cũ trước, mới sau) để gia sư nhớ ngữ cảnh.
        if (rows.size() < maxHistoryTurns) {
            List<String[]> before = new ArrayList<>(jdbc.query("""
                    SELECT t.learner_text, t.ai_reply FROM ai_turn t JOIN ai_session s ON s.resumed_from_id = t.session_id
                     WHERE s.id = :id AND t.learner_text IS NOT NULL
                     ORDER BY t.turn_index DESC LIMIT :n""",
                    new MapSqlParameterSource("id", job.sessionId()).addValue("n", maxHistoryTurns - rows.size()),
                    (rs, i) -> new String[] {rs.getString("learner_text"), rs.getString("ai_reply")}));
            Collections.reverse(before);
            before.addAll(rows);
            rows = before;
        }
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

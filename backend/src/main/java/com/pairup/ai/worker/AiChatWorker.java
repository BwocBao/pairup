package com.pairup.ai.worker;

import com.pairup.ai.llm.ChatRequest;
import com.pairup.ai.llm.LlmClient;
import com.pairup.ai.llm.LlmReply;
import com.pairup.messaging.Queues;
import com.pairup.messaging.WorkRetry;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Worker hội thoại: lấy một việc từ hàng đợi ai.chat, nhờ {@link LlmClient} sinh lời đáp rồi ghi vào ai_turn.
 *
 * Nội dung việc (JSON): {@code {"sessionId": "<uuid>", "turnIndex": 3, "learnerText": "...", "sttConfidence": 0.92, "speakingSeconds": 4.5}}.
 * Hai số cuối tùy chọn (app báo): chúng được ghi vào ai_turn làm đầu vào cho điểm phát âm và tốc độ nói của bản nhận xét cuối buổi.
 *
 * Xử lý lặp lại an toàn (RabbitMQ giao "ít nhất một lần", có thể trùng): kiểm tra lượt đã có chưa TRƯỚC khi gọi LLM (đỡ tốn một lần gọi),
 * và ghi bằng INSERT ... ON CONFLICT DO NOTHING theo UNIQUE(session_id, turn_index) (hai bản worker cùng xử lý một việc thì chỉ một dòng).
 *
 * Lỗi: việc hỏng vĩnh viễn (JSON sai, thiếu trường, buổi luyện không tồn tại) chuyển thẳng sang ai.chat.dlq, không thử lại vô ích.
 * Lỗi tạm thời (LLM lỗi, CSDL chập chờn) được {@link WorkRetry} thử lại (mặc định 3 lần, nghỉ lùi dần) rồi mới sang thư chết.
 * Ack: bộ nhận tin chỉ xác nhận SAU KHI hàm này chạy xong không lỗi; server sập giữa chừng thì RabbitMQ giao lại việc.
 */
@Component
public class AiChatWorker {

    private static final Logger log = LoggerFactory.getLogger(AiChatWorker.class);
    private static final int MAX_TEXT = 4000;
    /** Một lượt nói quá bấy nhiêu giây là số liệu vô lý (app lỗi hoặc cố làm sai điểm). */
    private static final double MAX_TURN_SECONDS = 600;

    private final NamedParameterJdbcTemplate jdbc;
    private final LlmClient llm;
    private final JsonMapper json;
    private final WorkRetry retry;

    public AiChatWorker(NamedParameterJdbcTemplate jdbc, LlmClient llm, JsonMapper json, WorkRetry retry) {
        this.jdbc = jdbc;
        this.llm = llm;
        this.json = json;
        this.retry = retry;
    }

    @RabbitListener(queues = Queues.AI_CHAT)
    public void onMessage(Message message) {
        ChatRequest request = parse(message);
        retry.run("ai.chat " + request.sessionId() + "#" + request.turnIndex(), () -> process(request));
    }

    private void process(ChatRequest request) {
        if (!sessionExists(request.sessionId())) {
            // Buổi luyện đã bị xóa (hoặc chưa từng có): không tốn một lần gọi LLM, và thử lại cũng không khác đi.
            throw new AmqpRejectAndDontRequeueException("Buổi luyện " + request.sessionId() + " không tồn tại");
        }
        if (alreadyDone(request)) {
            log.debug("Lượt {}#{} đã có, bỏ qua (tin trùng)", request.sessionId(), request.turnIndex());
            return;
        }
        LlmReply reply = llm.reply(request);
        try {
            int inserted = jdbc.update("""
                    INSERT INTO ai_turn (session_id, turn_index, learner_text, stt_confidence, speaking_seconds, ai_reply, provider, model_name, ttft_ms, latency_ms, tokens_in, tokens_out)
                    VALUES (:sessionId, :turnIndex, :learnerText, :stt, :seconds, :reply, :provider, :model, :ttft, :latency, :tokensIn, :tokensOut)
                    ON CONFLICT (session_id, turn_index) DO NOTHING""",
                    new MapSqlParameterSource()
                            .addValue("sessionId", request.sessionId()).addValue("turnIndex", request.turnIndex()).addValue("learnerText", request.learnerText())
                            .addValue("stt", request.sttConfidence()).addValue("seconds", request.speakingSeconds())
                            .addValue("reply", reply.text()).addValue("provider", reply.provider()).addValue("model", reply.model())
                            .addValue("ttft", reply.ttftMs()).addValue("latency", reply.latencyMs())
                            .addValue("tokensIn", reply.tokensIn()).addValue("tokensOut", reply.tokensOut()));
            if (inserted == 0) {
                log.debug("Lượt {}#{} đã được bản khác ghi trước, bỏ qua", request.sessionId(), request.turnIndex());
            }
        } catch (DataIntegrityViolationException e) {
            // Buổi luyện bị xóa đúng lúc đang xử lý (vi phạm khóa ngoại; kiểm tra ở đầu hàm không bắt được): thử lại cũng vậy, đưa thẳng vào thư chết.
            throw new AmqpRejectAndDontRequeueException("Không ghi được lượt " + request.sessionId() + "#" + request.turnIndex(), e);
        }
    }

    private boolean sessionExists(UUID sessionId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM ai_session WHERE id = :id AND deleted_at IS NULL",
                new MapSqlParameterSource("id", sessionId), Integer.class);
        return n != null && n > 0;
    }

    private boolean alreadyDone(ChatRequest request) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM ai_turn WHERE session_id = :sessionId AND turn_index = :turnIndex",
                new MapSqlParameterSource("sessionId", request.sessionId()).addValue("turnIndex", request.turnIndex()), Integer.class);
        return n != null && n > 0;
    }

    /** Số tùy chọn trong khoảng 0..{@code max}: vắng hoặc null thì null; có mà không phải số hoặc ngoài khoảng thì lỗi (việc hỏng vĩnh viễn). */
    private static Double optionalNumber(JsonNode node, String field, double max) {
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull()) {
            return null;
        }
        if (!value.isNumber() || value.asDouble() < 0 || value.asDouble() > max) {
            throw new IllegalArgumentException(field + " phải là số từ 0 đến " + max);
        }
        return value.asDouble();
    }

    /** Đọc và kiểm tra nội dung việc. Sai thì ném AmqpRejectAndDontRequeueException (vào thư chết ngay). */
    private ChatRequest parse(Message message) {
        try {
            JsonNode node = json.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
            UUID sessionId = UUID.fromString(node.path("sessionId").asString(""));
            JsonNode turn = node.path("turnIndex");
            String text = node.path("learnerText").asString("");
            if (!turn.isInt() || turn.asInt() < 0) {
                throw new IllegalArgumentException("turnIndex phải là số nguyên không âm");
            }
            if (text.isBlank() || text.length() > MAX_TEXT) {
                throw new IllegalArgumentException("learnerText rỗng hoặc dài hơn " + MAX_TEXT + " ký tự");
            }
            return new ChatRequest(sessionId, turn.asInt(), text, optionalNumber(node, "sttConfidence", 1), optionalNumber(node, "speakingSeconds", MAX_TURN_SECONDS));
        } catch (RuntimeException e) {
            throw new AmqpRejectAndDontRequeueException("Nội dung việc ai.chat không hợp lệ: " + e.getMessage(), e);
        }
    }
}

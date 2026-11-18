package com.pairup.ai.realtime;

import com.pairup.ai.dto.AiEvent;
import com.pairup.ai.dto.HintSuggestion;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

/**
 * Đẩy sự kiện hội thoại AI tới app ở kênh riêng {@code /user/queue/ai} (xem {@link AiEvent}). convertAndSendToUser tìm MỌI kết nối đang mở của người dùng
 * (nhiều thiết bị cùng nhận). Người đang offline thì không nhận gì và không có lỗi: lời đáp đã nằm trong ai_turn nên app lấy bù bằng {@code GET /api/ai/sessions/{id}}.
 *
 * Lưu ý vận hành: bộ phát tin hiện là SimpleBroker TRONG BỘ NHỚ của từng bản server. Chạy nhiều bản server thì worker ở bản này không đẩy được tới người dùng
 * đang kết nối ở bản kia; khi đó phải đổi sang broker ngoài (RabbitMQ STOMP relay). Hiện chạy một bản nên chưa cần.
 */
@Component
public class AiEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(AiEventPublisher.class);
    private static final String QUEUE = "/queue/ai";

    private final SimpMessagingTemplate messaging;

    public AiEventPublisher(SimpMessagingTemplate messaging) {
        this.messaging = messaging;
    }

    public void ack(Long userId, UUID sessionId, int turnIndex, String clientTurnId) {
        push(userId, AiEvent.ack(sessionId, turnIndex, clientTurnId));
    }

    /** Một câu của lời đáp đang được sinh (truyền luồng): phát ngay khi câu đó xong, không chờ cả lời đáp. */
    public void sentence(Long userId, UUID sessionId, int turnIndex, int index, String text) {
        push(userId, AiEvent.sentence(sessionId, turnIndex, index, text));
    }

    /** Hết lời đáp đang truyền luồng: {@code fullText} là toàn văn, {@code sentenceCount} là tổng số câu đã phát. */
    public void replyEnd(Long userId, UUID sessionId, int turnIndex, String fullText, int sentenceCount) {
        push(userId, AiEvent.end(sessionId, turnIndex, fullText, sentenceCount));
    }

    /** Lời đáp đầy đủ của một lượt: lần lượt từng câu (REPLY_SENTENCE) rồi REPLY_END kèm toàn văn. */
    public void reply(Long userId, UUID sessionId, int turnIndex, String fullText) {
        List<String> sentences = SentenceSplitter.split(fullText);
        for (int i = 0; i < sentences.size(); i++) {
            push(userId, AiEvent.sentence(sessionId, turnIndex, i, sentences.get(i)));
        }
        push(userId, AiEvent.end(sessionId, turnIndex, fullText, sentences.size()));
    }

    public void correction(Long userId, UUID sessionId, int turnIndex, String original, String corrected, String explanationVi, String errorType) {
        push(userId, AiEvent.correction(sessionId, turnIndex, original, corrected, explanationVi, errorType));
    }

    public void hint(Long userId, UUID sessionId, String source, List<HintSuggestion> suggestions) {
        push(userId, AiEvent.hint(sessionId, source, suggestions));
    }

    public void interrupted(Long userId, UUID sessionId, Integer turnIndex, boolean cancelled) {
        push(userId, AiEvent.interrupted(sessionId, turnIndex, cancelled));
    }

    public void limitReached(Long userId, UUID sessionId, String reason, String clientTurnId) {
        push(userId, AiEvent.limitReached(sessionId, reason, clientTurnId));
    }

    public void error(Long userId, UUID sessionId, int turnIndex, String code, String message) {
        push(userId, AiEvent.error(sessionId, turnIndex, code, message));
    }

    private void push(Long userId, AiEvent event) {
        try {
            messaging.convertAndSendToUser(String.valueOf(userId), QUEUE, event);
        } catch (RuntimeException ex) {
            log.warn("Không đẩy được sự kiện AI {} cho người dùng {}: {}", event.type(), userId, ex.toString());
        }
    }
}

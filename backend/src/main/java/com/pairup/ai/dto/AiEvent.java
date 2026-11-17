package com.pairup.ai.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;

/**
 * Sự kiện hội thoại với gia sư AI, đẩy tới app ở kênh riêng {@code /user/queue/ai}. Trường {@code type}:
 *
 * ACK            server đã nhận và lưu lượt nói: {@code turnIndex} (số thứ tự lượt trong buổi) và {@code clientTurnId} (nếu app đã gửi) để app khớp bong bóng chat.
 * REPLY_SENTENCE một câu trả lời của gia sư: {@code index} (câu thứ mấy, từ 0) và {@code text}. App hiện phụ đề và đưa câu vào hàng đợi đọc (TextToSpeech) ngay.
 * REPLY_END      hết lời đáp của lượt đó: {@code text} là TOÀN BỘ lời đáp, {@code sentenceCount} là số câu đã gửi.
 * ERROR          AI không đáp được lượt này sau khi đã thử lại: {@code code} (AI_UNAVAILABLE) và {@code message}. Người học nói lại được.
 *
 * Các sự kiện của MỘT lượt luôn mang cùng {@code sessionId} và {@code turnIndex}. Thứ tự giữa ACK và REPLY_SENTENCE KHÔNG được bảo đảm (xử lý song song),
 * nên app khớp theo {@code turnIndex}, không dựa vào thứ tự đến. Mất kết nối giữa chừng thì lấy bù bằng {@code GET /api/ai/sessions/{id}}.
 * Trường không dùng cho loại sự kiện đó bị bỏ khỏi JSON.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AiEvent(String type, UUID sessionId, int turnIndex, String clientTurnId, Integer index, String text,
                      Integer sentenceCount, String code, String message) {

    public static AiEvent ack(UUID sessionId, int turnIndex, String clientTurnId) {
        return new AiEvent("ACK", sessionId, turnIndex, clientTurnId, null, null, null, null, null);
    }

    public static AiEvent sentence(UUID sessionId, int turnIndex, int index, String text) {
        return new AiEvent("REPLY_SENTENCE", sessionId, turnIndex, null, index, text, null, null, null);
    }

    public static AiEvent end(UUID sessionId, int turnIndex, String fullText, int sentenceCount) {
        return new AiEvent("REPLY_END", sessionId, turnIndex, null, null, fullText, sentenceCount, null, null);
    }

    public static AiEvent error(UUID sessionId, int turnIndex, String code, String message) {
        return new AiEvent("ERROR", sessionId, turnIndex, null, null, null, null, code, message);
    }
}

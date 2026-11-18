package com.pairup.ai.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.UUID;

/**
 * Sự kiện hội thoại với gia sư AI, đẩy tới app ở kênh riêng {@code /user/queue/ai}. Trường {@code type}:
 *
 * ACK            server đã nhận và lưu lượt nói: {@code turnIndex} (số thứ tự lượt trong buổi) và {@code clientTurnId} (nếu app đã gửi) để app khớp bong bóng chat.
 * REPLY_SENTENCE một câu trả lời của gia sư: {@code index} (câu thứ mấy, từ 0) và {@code text}. App hiện phụ đề và đưa câu vào hàng đợi đọc (TextToSpeech) ngay.
 * REPLY_END      hết lời đáp của lượt đó: {@code text} là TOÀN BỘ lời đáp, {@code sentenceCount} là số câu đã gửi.
 * CORRECTION     thẻ sửa lỗi cho câu người học vừa nói (chỉ gửi khi buổi chọn correctionMode = IMMEDIATE và AI đủ chắc là có lỗi): {@code original} (câu đã nói),
 *                {@code corrected} (câu đã sửa), {@code explanationVi} (giải thích bằng tiếng Việt), {@code errorType}. Chế độ END thì không gửi: xem lỗi ở bản nhận xét cuối buổi.
 * HINT           gợi ý "tôi nên nói gì": {@code suggestions} (tối đa 3 mục {@code text} là câu tiếng Anh nên nói và {@code noteVi} là ghi chú ngắn tiếng Việt khi nào dùng) và {@code source}:
 *                {@code AI} (AI nghĩ ra theo câu gia sư vừa nói) hoặc {@code SCENARIO} (mẫu câu có sẵn của kịch bản mà người học chưa dùng, khi AI không dùng được hoặc đã hết lượt gợi ý bằng AI
 *                của buổi; không có {@code noteVi}). {@code phrases} là danh sách {@code text} (giữ cho app bản cũ).
 * INTERRUPTED    trả lời cho "Ngắt": {@code cancelled} = true nếu đã hủy một lượt đang chờ gia sư đáp ({@code turnIndex} của lượt đó), false nếu không có gì để hủy.
 * LIMIT_REACHED  buổi đã chạm giới hạn, lượt vừa gửi KHÔNG được nhận: {@code reason} (MAX_TURNS hoặc MAX_DURATION). App nên cho kết thúc buổi và xem nhận xét.
 * ERROR          AI không đáp được lượt này sau khi đã thử lại: {@code code} (AI_UNAVAILABLE) và {@code message}. Người học nói lại được.
 *
 * Các sự kiện của MỘT lượt mang cùng {@code sessionId} và {@code turnIndex}. Thứ tự giữa ACK, REPLY_SENTENCE và CORRECTION KHÔNG được bảo đảm (xử lý song song),
 * nên app khớp theo {@code turnIndex}, không dựa vào thứ tự đến (riêng các REPLY_SENTENCE của một lượt đến đúng thứ tự). Mất kết nối giữa chừng thì lấy bù bằng
 * {@code GET /api/ai/sessions/{id}}. Trường không dùng cho loại sự kiện đó bị bỏ khỏi JSON.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AiEvent(String type, UUID sessionId, Integer turnIndex, String clientTurnId, Integer index, String text,
                      Integer sentenceCount, String code, String message, String original, String corrected,
                      String explanationVi, String errorType, List<String> phrases, String reason, Boolean cancelled,
                      List<HintSuggestion> suggestions, String source) {

    public static AiEvent ack(UUID sessionId, int turnIndex, String clientTurnId) {
        return new AiEvent("ACK", sessionId, turnIndex, clientTurnId, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    public static AiEvent sentence(UUID sessionId, int turnIndex, int index, String text) {
        return new AiEvent("REPLY_SENTENCE", sessionId, turnIndex, null, index, text, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    public static AiEvent end(UUID sessionId, int turnIndex, String fullText, int sentenceCount) {
        return new AiEvent("REPLY_END", sessionId, turnIndex, null, null, fullText, sentenceCount, null, null, null, null, null, null, null, null, null, null, null);
    }

    public static AiEvent error(UUID sessionId, int turnIndex, String code, String message) {
        return new AiEvent("ERROR", sessionId, turnIndex, null, null, null, null, code, message, null, null, null, null, null, null, null, null, null);
    }

    public static AiEvent correction(UUID sessionId, int turnIndex, String original, String corrected, String explanationVi, String errorType) {
        return new AiEvent("CORRECTION", sessionId, turnIndex, null, null, null, null, null, null, original, corrected, explanationVi, errorType, null, null, null, null, null);
    }

    public static AiEvent hint(UUID sessionId, String source, List<HintSuggestion> suggestions) {
        return new AiEvent("HINT", sessionId, null, null, null, null, null, null, null, null, null, null, null,
                suggestions.stream().map(HintSuggestion::text).toList(), null, null, suggestions, source);
    }

    /** {@code turnIndex} null khi không có lượt nào để hủy. */
    public static AiEvent interrupted(UUID sessionId, Integer turnIndex, boolean cancelled) {
        return new AiEvent("INTERRUPTED", sessionId, turnIndex, null, null, null, null, null, null, null, null, null, null, null, null, cancelled, null, null);
    }

    public static AiEvent limitReached(UUID sessionId, String reason, String clientTurnId) {
        return new AiEvent("LIMIT_REACHED", sessionId, null, clientTurnId, null, null, null, null, null, null, null, null, null, null, reason, null, null, null);
    }
}

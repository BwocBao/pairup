package com.pairup.ai.dto;

import java.util.UUID;

/**
 * Nội dung khung {@code /app/ai/say}: một lượt người học vừa nói (đã nhận dạng ra chữ và được người dùng xác nhận).
 * Kiểm tra giá trị nằm ở {@code AiConversationService.say}, không dùng ràng buộc tự động, để lỗi báo về đúng kênh lỗi kèm {@code clientTurnId}.
 *
 * @param sessionId mã buổi luyện đang chạy
 * @param text câu đã nói, không rỗng, tối đa 1000 ký tự
 * @param sttConfidence độ tin cậy nhận dạng giọng nói của app (0 đến 1), tùy chọn; dùng cho điểm phát âm ước lượng
 * @param speakingSeconds thời gian người dùng nói thật trong lượt này, giây (0 đến 600), tùy chọn; dùng cho tốc độ nói và phút luyện
 * @param clientTurnId mã do app tự đặt cho lượt này (tối đa 40 ký tự), tùy chọn; server trả lại y nguyên ở sự kiện ACK và ở lỗi để app khớp với bong bóng chat vừa hiện
 */
public record SayRequest(UUID sessionId, String text, Double sttConfidence, Double speakingSeconds, String clientTurnId) {
}

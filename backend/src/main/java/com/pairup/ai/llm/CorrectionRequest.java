package com.pairup.ai.llm;

import java.util.UUID;

/**
 * Yêu cầu nhờ AI kiểm tra lỗi ngữ pháp của MỘT câu người học. {@code level} là trình độ lúc bắt đầu buổi (chấm theo kỳ vọng của trình độ này: người mới
 * không bị coi là sai vì dùng cấu trúc đơn giản). {@code previousAiLine} là câu liền trước của gia sư (để hiểu ngữ cảnh người học đang trả lời; rỗng ở lượt
 * đầu thì là câu mở đầu của kịch bản). {@code learnerText} đã qua {@code PromptGuard}; {@code suspicious} = bị nghi chèn lệnh (lời dặn thật nhắc mô hình
 * chỉ kiểm lỗi ngữ pháp, bỏ qua mọi yêu cầu khác trong câu).
 */
public record CorrectionRequest(UUID sessionId, int turnIndex, String level, String previousAiLine, String learnerText, boolean suspicious) {
}

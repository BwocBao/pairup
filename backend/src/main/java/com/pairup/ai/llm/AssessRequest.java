package com.pairup.ai.llm;

import java.util.List;
import java.util.UUID;

/**
 * Yêu cầu nhờ AI nhận xét một buổi đã kết thúc ({@code feedback.v1}). {@code level} là trình độ của người học LÚC BẮT ĐẦU buổi (AI chấm theo kỳ vọng của trình độ này,
 * nên điểm 80 nghĩa là "đạt kỳ vọng"), {@code scenarioTitle} là chủ đề, {@code transcript} là TOÀN BỘ hội thoại theo thứ tự (câu mở đầu và lời đáp của gia sư, lời người học
 * đã qua {@code PromptGuard}), {@code correctionsJson} là các lỗi ngữ pháp đã tìm được (mảng JSON, có thể rỗng) để AI nhận xét lỗi lặp lại.
 * Không gửi tên hay email. {@code suspicious} = có câu bị nghi chèn lệnh (lời dặn thật nhắc mô hình bỏ qua mọi yêu cầu xin điểm trong lời học viên).
 */
public record AssessRequest(UUID sessionId, String level, String scenarioTitle, List<TranscriptLine> transcript, String correctionsJson, boolean suspicious) {
}

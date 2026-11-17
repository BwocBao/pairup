package com.pairup.ai.llm;

import java.util.List;
import java.util.UUID;

/**
 * Yêu cầu nhờ AI nhận xét một buổi đã kết thúc. {@code level} là trình độ của người học LÚC BẮT ĐẦU buổi (AI chấm theo kỳ vọng của trình độ này,
 * nên điểm 80 nghĩa là "đạt kỳ vọng"), {@code scenarioTitle} là chủ đề, {@code learnerTexts} là các câu người học đã nói theo thứ tự.
 * Chỉ gửi lời của người học, không gửi tên hay email.
 */
public record AssessRequest(UUID sessionId, String level, String scenarioTitle, List<String> learnerTexts) {
}

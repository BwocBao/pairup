package com.pairup.ai.llm;

import java.util.UUID;

/**
 * Một lượt nói cần gia sư đáp lại. Bản thật sẽ cần thêm kịch bản, lịch sử hội thoại và ai_memory để dựng lời dặn; thêm các trường đó khi nối LLM thật.
 *
 * @param sttConfidence độ tin cậy nhận dạng giọng nói của app (0..1), null nếu app không báo; dùng cho điểm phát âm, KHÔNG gửi cho LLM
 * @param speakingSeconds thời gian người dùng nói thật trong lượt này (giây), null nếu app không báo; dùng cho tốc độ nói và phút luyện
 */
public record ChatRequest(UUID sessionId, int turnIndex, String learnerText, Double sttConfidence, Double speakingSeconds) {
}

package com.pairup.ai.llm;

import java.util.UUID;

/**
 * Một lượt nói cần gia sư đáp lại. Bản thật sẽ cần thêm kịch bản, lịch sử hội thoại và ai_memory để dựng lời dặn; thêm các trường đó khi nối LLM thật.
 * Chỉ có lời người học: độ tin cậy giọng nói và thời gian nói không gửi cho LLM (chúng chỉ phục vụ chấm điểm).
 */
public record ChatRequest(UUID sessionId, int turnIndex, String learnerText) {
}

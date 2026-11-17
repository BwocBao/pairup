package com.pairup.ai.llm;

/**
 * Một lượt trong lịch sử hội thoại gửi kèm cho mô hình: lời người học ({@code learner = true}, đã qua PromptGuard) hoặc lời gia sư đã đáp.
 */
public record ChatMessage(boolean learner, String text) {
}

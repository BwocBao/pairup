package com.pairup.ai.llm;

import java.util.UUID;

/**
 * Yêu cầu nhờ AI gợi ý "tôi nên nói gì" cho người học đang bí ({@code hint.v1}). {@code level} là trình độ lúc bắt đầu buổi, {@code previousAiLine} là câu gia sư vừa nói
 * (hoặc câu mở đầu của kịch bản nếu gia sư chưa đáp lượt nào), {@code maxWords} là số từ tối đa của mỗi câu gợi ý.
 */
public record SuggestRequest(UUID sessionId, String level, String scenarioTitle, String previousAiLine, int maxWords) {
}

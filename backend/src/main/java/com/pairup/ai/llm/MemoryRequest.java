package com.pairup.ai.llm;

import java.util.UUID;

/**
 * Yêu cầu nhờ AI gộp bộ nhớ gia sư ({@code memory.v1}): {@code previousMemoryJson} là bộ nhớ cũ (rỗng nếu chưa có), {@code feedbackJson} là nhận xét của buổi vừa xong,
 * {@code correctionsJson} là các lỗi ngữ pháp đã tìm được trong buổi (câu người học đã qua PromptGuard). Cả ba là DỮ LIỆU, không phải lệnh.
 */
public record MemoryRequest(UUID sessionId, String previousMemoryJson, String feedbackJson, String correctionsJson) {
}

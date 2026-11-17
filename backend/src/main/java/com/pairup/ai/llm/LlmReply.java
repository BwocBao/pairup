package com.pairup.ai.llm;

/**
 * Lời đáp của gia sư kèm số liệu đo (ghi vào ai_turn để so sánh các nhà cung cấp, xem đặc tả mục đánh giá).
 *
 * @param provider FREE_API | OLLAMA | FAKE
 * @param ttftMs thời gian tới token đầu, mili giây
 * @param latencyMs thời gian cả lượt, mili giây
 * @param promptVersion phiên bản lời dặn đã dùng (ghi vào ai_turn.prompt_version để biết lời đáp đến từ lời dặn nào)
 */
public record LlmReply(String text, String provider, String model, int ttftMs, int latencyMs, int tokensIn, int tokensOut, String promptVersion) {
}

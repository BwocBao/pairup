package com.pairup.ai.llm;

/**
 * Trả lời THÔ của AI cho một yêu cầu gộp bộ nhớ: chuỗi JSON theo mẫu
 * {@code {"summary": "...", "frequent_errors": [...], "vocab_to_review": [...], "interests": [...]}}.
 * KHÔNG tin chuỗi này: {@code MemoryParser} kiểm tra trước khi lưu.
 *
 * @param provider FREE_API | OLLAMA | FAKE
 * @param promptVersion phiên bản lời dặn đã dùng
 */
public record MemoryReply(String json, String provider, String model, String promptVersion) {
}

package com.pairup.ai.llm;

/**
 * Trả lời THÔ của AI cho một yêu cầu gợi ý: chuỗi JSON theo mẫu {@code {"suggestions": [{"text": "...", "note_vi": "..."}]}}.
 * KHÔNG tin chuỗi này: {@code HintParser} kiểm tra trước khi dùng.
 *
 * @param provider FREE_API | OLLAMA | FAKE
 * @param promptVersion phiên bản lời dặn đã dùng
 */
public record SuggestReply(String json, String provider, String model, String promptVersion) {
}

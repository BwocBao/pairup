package com.pairup.ai.llm;

/**
 * Trả lời THÔ của AI cho một yêu cầu kiểm lỗi: chuỗi JSON theo mẫu
 * {@code {"has_error": true, "error_count": 1, "error_type": "GRAMMAR", "corrected": "I went home", "explanation_vi": "...", "confidence": 0.9}}.
 * KHÔNG tin chuỗi này: {@code CorrectionParser} kiểm tra kiểu và khoảng giá trị trước khi dùng.
 *
 * @param provider FREE_API | OLLAMA | FAKE
 * @param promptVersion phiên bản lời dặn đã dùng
 */
public record CorrectionReply(String json, String provider, String model, String promptVersion) {
}

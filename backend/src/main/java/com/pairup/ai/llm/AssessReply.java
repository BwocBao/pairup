package com.pairup.ai.llm;

/**
 * Trả lời THÔ của AI cho một yêu cầu nhận xét: một chuỗi JSON theo mẫu
 * {@code {"vocab_appropriateness": 0-100, "new_words": [...], "strengths": [...], "suggestion": "..."}}.
 * KHÔNG tin chuỗi này: {@code AssessmentParser} kiểm tra kiểu và khoảng giá trị trước khi dùng (mô hình hay trả sai định dạng).
 *
 * @param provider FREE_API | OLLAMA | FAKE
 * @param promptVersion phiên bản lời dặn đã dùng, ghi vào bản nhận xét để biết điểm đến từ lời dặn nào
 */
public record AssessReply(String json, String provider, String model, String promptVersion) {
}

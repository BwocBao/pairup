package com.pairup.ai.llm;

/**
 * Bối cảnh của buổi luyện để dựng lời dặn cho gia sư: lấy từ kịch bản (bảng scenario), trình độ người học LÚC BẮT ĐẦU buổi và chế độ sửa lỗi người học đã chọn.
 *
 * @param level trình độ CEFR của người học (A1 đến C2): gia sư dùng từ vựng và ngữ pháp vừa sức
 * @param scenarioTitle tên tình huống, ví dụ "Ordering food"
 * @param role vai gia sư đóng, ví dụ "a friendly waiter"
 * @param setting bối cảnh một hai câu
 * @param learnerGoal điều người học cần làm được trong buổi
 * @param openingLine câu gia sư đã nói mở đầu (người học đã nghe), để gia sư nối tiếp tự nhiên
 * @param correctionMode IMMEDIATE (gia sư tự nhiên nhắc lại đúng khi người học sai rõ ràng) hoặc END (không sửa giữa buổi)
 */
public record ChatContext(String level, String scenarioTitle, String role, String setting, String learnerGoal, String openingLine, String correctionMode) {
}

package com.pairup.admin.scenario.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * Một kịch bản luyện với gia sư AI, ĐẦY ĐỦ các trường (kể cả vai AI, câu mở đầu, mẫu câu) để admin xem và sửa.
 * App của người dùng chỉ nhận bản rút gọn ở {@code GET /api/ai/scenarios}.
 */
public record AdminScenarioResponse(
        @Schema(description = "Mã kịch bản (chữ thường, số, gạch dưới), không đổi sau khi tạo.", example = "ordering_food")
        String id,
        @Schema(description = "Tên hiển thị (tiếng Anh).", example = "Ordering food")
        String title,
        @Schema(description = "Mức khó A1 đến C2.", example = "A2")
        String level,
        @Schema(description = "Mục tiêu liên quan: DAILY, TRAVEL, WORK, EXAM, FUN.", example = "[\"DAILY\", \"TRAVEL\"]")
        List<String> goals,
        @Schema(description = "Vai gia sư AI đóng (tiếng Anh), thay vào lời dặn.", example = "a friendly waiter in a casual restaurant")
        String role,
        @Schema(description = "Bối cảnh một hai câu (tiếng Anh).", example = "The learner is a customer arriving at a restaurant.")
        String setting,
        @Schema(description = "Điều người học cần làm được (tiếng Anh).", example = "Order food and drinks and ask for the bill politely.")
        String learnerGoal,
        @Schema(description = "Câu AI nói trước để buổi bắt đầu ngay.", example = "Good evening! Do you have a reservation?")
        String openingLine,
        @Schema(description = "3 đến 5 mẫu câu gợi ý (hiện ở nút \"Tôi nên nói gì?\").", example = "[\"I'd like to order...\", \"What do you recommend?\", \"Could we have the bill, please?\"]")
        List<String> suggestedPhrases,
        @Schema(description = "Thời lượng dự kiến dạng \"thấp-cao\" tính bằng phút.", example = "5-10")
        String estimatedMinutes,
        @Schema(description = "`true` = đang hiện ở app; `false` = đã ẩn.", example = "true")
        boolean active) {
}

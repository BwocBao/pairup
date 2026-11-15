package com.pairup.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * Một chủ đề luyện với gia sư AI để hiện trong danh sách. Cố ý KHÔNG trả vai AI (`role`), câu mở đầu và mẫu câu gợi ý:
 * đó là dữ liệu của buổi luyện (lời dặn cho mô hình), app nhận khi bắt đầu buổi chứ không cần ở màn chọn chủ đề.
 */
public record ScenarioResponse(
        @Schema(description = "Mã chủ đề (chữ thường, gạch dưới), không đổi sau khi tạo. Gửi lên khi bắt đầu buổi luyện.", example = "ordering_food")
        String id,
        @Schema(description = "Tên hiển thị (tiếng Anh, vì đây là tên tình huống luyện).", example = "Ordering food")
        String title,
        @Schema(description = "Mức khó A1 đến C2.", example = "A2")
        String level,
        @Schema(description = "Mục tiêu liên quan, cùng bộ giá trị với hồ sơ: DAILY, TRAVEL, WORK, EXAM, FUN.", example = "[\"DAILY\", \"TRAVEL\"]")
        List<String> goals,
        @Schema(description = "Bối cảnh một hai câu (tiếng Anh).", example = "The learner is a customer arriving at a restaurant and wants to order a meal and ask for the bill.")
        String setting,
        @Schema(description = "Điều người học cần làm được trong buổi (tiếng Anh).", example = "Order food and drinks, ask about the menu, and ask for the bill politely.")
        String learnerGoal,
        @Schema(description = "Thời lượng dự kiến, đơn vị phút.", example = "5-10")
        String estimatedMinutes,
        @Schema(description = "true nếu buổi luyện chủ đề này được TÍNH vào tiến độ lên trình độ (mức chủ đề bằng hoặc cao hơn trình độ hiện tại của bạn). "
                + "false thì app hiện nhãn \"Không tính vào tiến độ lên trình độ\". Server tính theo trình độ hiện tại trong hồ sơ.", example = "true")
        boolean countsForLevel) {
}

package com.pairup.admin.scenario.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * Sửa một kịch bản: gửi trường nào đổi trường đó, phải gửi ít nhất một trường. Không đổi được mã.
 * Quy tắc từng trường giống lúc thêm ({@link CreateScenarioRequest}).
 */
public record UpdateScenarioRequest(
        @Schema(description = "Tên hiển thị mới (1 đến 80 ký tự).", nullable = true, example = "Booking a taxi by phone")
        String title,
        @Schema(description = "Mức khó mới. Chỉ ảnh hưởng buổi luyện BẮT ĐẦU SAU đó (buổi cũ giữ mức lúc bắt đầu).", nullable = true, example = "B1")
        String level,
        @Schema(description = "Danh sách mục tiêu mới (thay toàn bộ danh sách cũ).", nullable = true, example = "[\"TRAVEL\"]")
        List<String> goals,
        @Schema(description = "Vai AI mới.", nullable = true)
        String role,
        @Schema(description = "Bối cảnh mới.", nullable = true)
        String setting,
        @Schema(description = "Việc cần làm mới.", nullable = true)
        String learnerGoal,
        @Schema(description = "Câu mở đầu mới.", nullable = true)
        String openingLine,
        @Schema(description = "Danh sách mẫu câu mới (3 đến 5, thay toàn bộ danh sách cũ).", nullable = true)
        List<String> suggestedPhrases,
        @Schema(description = "Thời lượng dự kiến mới.", nullable = true, example = "5-10")
        String estimatedMinutes,
        @Schema(description = "`false` = ẩn kịch bản; `true` = hiện lại.", nullable = true, example = "false")
        Boolean active) {
}

package com.pairup.progress.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Kết quả khai báo một buổi luyện thử. */
public record DevPracticeResponse(
        @Schema(description = "true nếu buổi này được tính; false nếu dưới 30 giây (bị bỏ qua).", example = "true")
        boolean counted,
        @Schema(description = "Mục tiêu hôm nay SAU khi khai báo (giống GET /api/goals/today).")
        GoalTodayResponse today) {
}

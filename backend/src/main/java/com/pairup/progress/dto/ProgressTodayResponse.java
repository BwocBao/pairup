package com.pairup.progress.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;

/** Tiến độ mục tiêu của HÔM NAY (bản gọn của `GET /api/goals/today`, không kèm danh sách buổi). */
public record ProgressTodayResponse(
        @Schema(description = "Ngày đang xét, theo giờ Việt Nam.", example = "2026-11-07")
        LocalDate date,
        @Schema(description = "Trạng thái: NOT_STARTED (chưa luyện hôm nay), IN_PROGRESS (đã luyện nhưng chưa đủ), ACHIEVED (đã đạt mục tiêu).",
                allowableValues = {"NOT_STARTED", "IN_PROGRESS", "ACHIEVED"}, example = "IN_PROGRESS")
        String state,
        @Schema(description = "Mục tiêu của hôm nay, tính bằng phút (đã khóa từ đầu ngày).", example = "10")
        int goalMinutes,
        @Schema(description = "Số GIÂY đã luyện hôm nay (AI và người).", example = "420")
        long doneSeconds) {
}

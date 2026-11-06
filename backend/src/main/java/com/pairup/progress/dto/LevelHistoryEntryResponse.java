package com.pairup.progress.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** Một bước trong hành trình trình độ. */
public record LevelHistoryEntryResponse(
        @Schema(description = "Trình độ trước bước này (A1, A2, B1, B2, C1, C2). null ở bước đầu tiên (lúc đăng ký).", nullable = true, example = "B1")
        String fromLevel,
        @Schema(description = "Trình độ sau bước này.", example = "B2")
        String toLevel,
        @Schema(description = "Lý do: `INITIAL` (trình độ khởi đầu chọn lúc đăng ký) hoặc `AUTO` (hệ thống tự nâng khi đủ điều kiện).",
                allowableValues = {"INITIAL", "AUTO"}, example = "AUTO")
        String reason,
        @Schema(description = "Lúc bước này xảy ra (UTC). App đổi sang giờ máy để hiện ngày.", example = "2026-10-20T08:15:00Z")
        Instant createdAt) {
}

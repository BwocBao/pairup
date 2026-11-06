package com.pairup.progress.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Tổng thời gian đã nói, tính bằng GIÂY (app tự đổi sang phút hoặc giờ để hiện). */
public record ProgressTotalsResponse(
        @Schema(description = "Tuần này (từ thứ Hai đến nay, giờ Việt Nam): tổng số giây nói với người và với AI.", example = "5400")
        long weekSeconds,
        @Schema(description = "Tháng này (từ ngày mùng 1 đến nay): tổng số giây.", example = "21600")
        long monthSeconds,
        @Schema(description = "Từ trước đến nay: tổng số giây.", example = "90000")
        long allSeconds,
        @Schema(description = "Từ trước đến nay: số giây nói với AI (nằm trong `allSeconds`).", example = "30000")
        long allAiSeconds,
        @Schema(description = "Từ trước đến nay: số giây nói với người (nằm trong `allSeconds`).", example = "60000")
        long allHumanSeconds) {
}

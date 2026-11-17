package com.pairup.progress.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Một điều kiện để lên trình độ kế tiếp. */
public record LevelConditionResponse(
        @Schema(description = "Mức cần đạt (phút, ngày hoặc điểm, tùy điều kiện).", example = "300")
        int required,
        @Schema(description = "Mức hiện tại của người dùng, cùng đơn vị với `required`.", example = "180")
        int current,
        @Schema(description = "Mức hoàn thành của riêng điều kiện này, 0 đến 100 (đã giới hạn ở 100).", example = "60")
        int percent,
        @Schema(description = "false nếu hệ thống chưa tính được điều kiện này: app nên hiện \"sắp có\" thay vì 0%. Hiện cả ba điều kiện đều tính được (luôn true).",
                example = "true")
        boolean available) {
}

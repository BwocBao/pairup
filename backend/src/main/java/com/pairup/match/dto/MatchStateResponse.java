package com.pairup.match.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** Trạng thái ghép cặp của người đang hỏi: rảnh, đang chờ, hoặc đã được ghép (kèm buổi đang diễn ra). */
public record MatchStateResponse(
        @Schema(description = "IDLE (không chờ, không trong buổi nào), WAITING (đang chờ ghép) hoặc MATCHED (đang trong một buổi, xem `session`).",
                allowableValues = {"IDLE", "WAITING", "MATCHED"}, example = "WAITING")
        String status,
        @Schema(description = "Lúc bắt đầu chờ (chỉ có khi WAITING). Dùng để hiện đồng hồ \"đang tìm...\".", nullable = true, example = "2026-11-01T09:30:00Z")
        Instant waitingSince,
        @Schema(description = "Buổi đang diễn ra, kèm token vào phòng gọi mới (chỉ có khi MATCHED).", nullable = true)
        MatchSessionResponse session) {
}

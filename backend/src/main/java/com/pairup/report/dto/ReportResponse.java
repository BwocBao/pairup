package com.pairup.report.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Báo cáo vừa gửi. Người bị báo cáo không được thông báo. */
public record ReportResponse(
        @Schema(description = "Mã báo cáo.", example = "7")
        Long id,
        @Schema(description = "Trạng thái: luôn là PENDING (đang chờ quản trị viên xem xét) khi vừa gửi.", allowableValues = {"PENDING"}, example = "PENDING")
        String status) {
}

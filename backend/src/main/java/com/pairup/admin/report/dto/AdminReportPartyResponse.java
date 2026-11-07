package com.pairup.admin.report.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Người báo cáo hoặc người bị báo cáo, đủ để admin nhận ra và bấm sang trang người dùng. */
public record AdminReportPartyResponse(
        @Schema(description = "Mã người dùng.", example = "42")
        Long id,
        @Schema(description = "Email (chữ thường).", example = "an.nguyen@gmail.com")
        String email,
        @Schema(description = "Tên hiển thị.", example = "Nguyễn An")
        String displayName,
        @Schema(description = "Trạng thái tài khoản lúc xem: `ACTIVE` hoặc `BANNED` (cho biết người bị báo cáo đã bị khóa chưa).",
                allowableValues = {"ACTIVE", "BANNED"}, example = "ACTIVE")
        String status) {
}

package com.pairup.admin.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** Ai đã khóa tài khoản, lúc nào, vì sao (lấy từ nhật ký admin; chỉ có khi tài khoản đang bị khóa). */
public record AdminBanInfoResponse(
        @Schema(description = "Mã của admin đã khóa.", example = "1")
        Long adminId,
        @Schema(description = "Tên hiển thị của admin đã khóa.", example = "Quản trị viên")
        String adminName,
        @Schema(description = "Lý do khóa admin đã nhập; null nếu không nhập.", nullable = true, example = "Quấy rối nhiều người")
        String reason,
        @Schema(description = "Lúc khóa (UTC).", example = "2026-11-06T14:00:00Z")
        Instant bannedAt) {
}

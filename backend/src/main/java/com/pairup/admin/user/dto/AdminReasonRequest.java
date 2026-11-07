package com.pairup.admin.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Lý do (tùy chọn) khi admin khóa hoặc mở khóa một tài khoản. Được ghi vào nhật ký thao tác của admin. */
public record AdminReasonRequest(
        @Schema(description = "Lý do, tối đa 500 ký tự (khoảng trắng hai đầu bị cắt, rỗng coi như không có). Bỏ trống được.", nullable = true,
                example = "Quấy rối nhiều người trong buổi ghép cặp")
        String reason) {
}

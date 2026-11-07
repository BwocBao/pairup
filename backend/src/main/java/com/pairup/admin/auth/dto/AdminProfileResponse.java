package com.pairup.admin.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Quản trị viên đang đăng nhập (để web admin hiện tên ở góc màn hình). */
public record AdminProfileResponse(
        @Schema(description = "Mã người dùng của tài khoản admin.", example = "1")
        Long id,
        @Schema(description = "Email đăng nhập (chữ thường).", example = "admin@pairup.test")
        String email,
        @Schema(description = "Tên hiển thị.", example = "Quản trị viên")
        String displayName) {
}

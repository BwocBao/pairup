package com.pairup.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Dữ liệu client gửi khi chỉ cần một email: "Gửi lại mã xác nhận" và "Quên mật khẩu". */
public record EmailRequest(
        @Schema(description = "Email của tài khoản.", example = "an.nguyen@gmail.com")
        @NotBlank @Email @Size(max = 255) String email) {
}

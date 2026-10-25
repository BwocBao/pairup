package com.pairup.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Dữ liệu client gửi khi chỉ cần một email: "Gửi lại mã xác nhận" và "Quên mật khẩu". */
public record EmailRequest(@NotBlank @Email @Size(max = 255) String email) {
}

package com.pairup.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Dữ liệu client gửi khi ĐẶT MẬT KHẨU MỚI (màn "Đặt mật khẩu mới"): resetToken nhận ở bước trước và mật khẩu mới.
 * Quy tắc mật khẩu giống lúc đăng ký (giải thích regex ở RegisterRequest).
 */
public record ResetPasswordRequest(
        @NotBlank @Size(max = 200) String resetToken,

        @NotBlank
        @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).{8,72}$",
                message = "Mật khẩu tối thiểu 8 ký tự, có chữ hoa, chữ thường và chữ số")
        String newPassword) {
}

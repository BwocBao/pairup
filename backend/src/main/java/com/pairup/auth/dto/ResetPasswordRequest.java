package com.pairup.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Dữ liệu client gửi khi ĐẶT MẬT KHẨU MỚI (màn "Đặt mật khẩu mới"): resetToken nhận ở bước trước và mật khẩu mới.
 * Quy tắc mật khẩu giống lúc đăng ký (giải thích regex ở RegisterRequest).
 */
public record ResetPasswordRequest(
        @Schema(description = "resetToken nhận ở bước nhập mã (dùng một lần, sống 10 phút).")
        @NotBlank @Size(max = 200) String resetToken,

        @NotBlank
        @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).{8,72}$",
                message = "Mật khẩu tối thiểu 8 ký tự, có chữ hoa, chữ thường và chữ số")
        @Schema(description = "Mật khẩu mới, 8 đến 72 ký tự, có chữ hoa, chữ thường và chữ số.", example = "Newpass99")
        String newPassword) {
}

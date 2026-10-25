package com.pairup.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Dữ liệu client gửi khi NHẬP MÃ QUÊN MẬT KHẨU (màn "Kiểm tra email"): email và mã 6 số nhận được. */
public record VerifyResetCodeRequest(
        @Schema(description = "Email đã nhập ở bước xin mã.", example = "an.nguyen@gmail.com")
        @NotBlank @Email @Size(max = 255) String email,
        @Schema(description = "Mã quên mật khẩu gồm đúng 6 chữ số, nhận qua email.", example = "482915")
        @NotBlank @Pattern(regexp = "\\d{6}", message = "Mã gồm đúng 6 chữ số") String code) {
}

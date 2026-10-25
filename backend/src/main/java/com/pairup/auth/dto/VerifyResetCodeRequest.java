package com.pairup.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Dữ liệu client gửi khi NHẬP MÃ QUÊN MẬT KHẨU (màn "Kiểm tra email"): email và mã 6 số nhận được. */
public record VerifyResetCodeRequest(
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Pattern(regexp = "\\d{6}", message = "Mã gồm đúng 6 chữ số") String code) {
}

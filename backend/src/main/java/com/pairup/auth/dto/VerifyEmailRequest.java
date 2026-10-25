package com.pairup.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Dữ liệu client gửi khi NHẬP MÃ XÁC NHẬN EMAIL. Mã phải đúng 6 chữ số (kiểm tra hình thức ở đây, kiểm tra mã
 * có đúng hay không ở EmailCodeService). deviceName là tên thiết bị cho phiên đăng nhập sẽ được mở ngay sau khi
 * xác nhận thành công (tùy chọn).
 */
public record VerifyEmailRequest(
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Pattern(regexp = "\\d{6}", message = "Mã gồm đúng 6 chữ số") String code,
        @Size(max = 100) String deviceName) {
}

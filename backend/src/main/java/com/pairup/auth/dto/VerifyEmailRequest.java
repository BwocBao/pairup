package com.pairup.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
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
        @Schema(description = "Email vừa đăng ký.", example = "an.nguyen@gmail.com")
        @NotBlank @Email @Size(max = 255) String email,
        @Schema(description = "Mã xác nhận gồm đúng 6 chữ số, nhận qua email.", example = "482915")
        @NotBlank @Pattern(regexp = "\\d{6}", message = "Mã gồm đúng 6 chữ số") String code,
        @Schema(description = "Tên thiết bị cho phiên đăng nhập mở ngay sau khi xác nhận (tùy chọn).", example = "Oppo Reno 15")
        @Size(max = 100) String deviceName) {
}

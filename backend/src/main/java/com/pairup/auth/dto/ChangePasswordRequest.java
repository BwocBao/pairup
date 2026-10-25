package com.pairup.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Dữ liệu client gửi khi ĐỔI MẬT KHẨU. Phải gửi mật khẩu hiện tại: nếu ai đó nhặt được điện thoại đang mở
 * khóa (access token còn hạn) thì vẫn KHÔNG đổi được mật khẩu nếu không biết mật khẩu cũ.
 * Quy tắc mật khẩu mới giống lúc đăng ký (xem giải thích regex ở RegisterRequest).
 */
public record ChangePasswordRequest(
        @Schema(description = "Mật khẩu hiện tại.", example = "Abcd1234")
        @NotBlank @Size(max = 200) String currentPassword,

        @NotBlank
        @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).{8,72}$",
                message = "Mật khẩu tối thiểu 8 ký tự, có chữ hoa, chữ thường và chữ số")
        @Schema(description = "Mật khẩu mới, 8 đến 72 ký tự, có chữ hoa, chữ thường, chữ số, và khác mật khẩu cũ.", example = "Newpass99")
        String newPassword,

        /** Tên thiết bị cho phiên đăng nhập mới được cấp sau khi đổi mật khẩu. Tùy chọn. */
        @Schema(description = "Tên thiết bị cho phiên đăng nhập mới được cấp sau khi đổi mật khẩu (tùy chọn).", example = "Oppo Reno 15")
        @Size(max = 100) String deviceName) {
}

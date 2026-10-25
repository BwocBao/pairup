package com.pairup.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Kết quả khi nhập ĐÚNG mã quên mật khẩu: chuỗi resetToken (dùng một lần) để app mang sang màn "Đặt mật khẩu mới".
 * expiresInSeconds là thời gian còn dùng được (600 giây); hết hạn thì người dùng phải xin mã lại từ đầu.
 */
public record ResetTokenResponse(
        @Schema(description = "Chuỗi dùng một lần để đặt mật khẩu mới ở bước 3. Giữ trong bộ nhớ, đừng lưu lâu dài.")
        String resetToken,
        @Schema(description = "Số giây resetToken còn dùng được (600).", example = "600")
        long expiresInSeconds) {
}

package com.pairup.auth.dto;

/**
 * Kết quả khi nhập ĐÚNG mã quên mật khẩu: chuỗi resetToken (dùng một lần) để app mang sang màn "Đặt mật khẩu mới".
 * expiresInSeconds là thời gian còn dùng được (600 giây); hết hạn thì người dùng phải xin mã lại từ đầu.
 */
public record ResetTokenResponse(String resetToken, long expiresInSeconds) {
}

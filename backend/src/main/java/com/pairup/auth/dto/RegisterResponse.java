package com.pairup.auth.dto;

/**
 * Kết quả ĐĂNG KÝ. Chưa có token: tài khoản đang chờ xác nhận email, app phải chuyển sang màn nhập mã.
 * - email                : email vừa đăng ký (đã chuẩn hóa chữ thường), app dùng lại ở màn nhập mã.
 * - verificationRequired : luôn true (tài khoản phải xác nhận email mới đăng nhập được).
 * - codeExpiresInSeconds : mã sống bao lâu (600 giây) để app hiển thị.
 * - resendAfterSeconds   : bao lâu nữa mới được bấm "Gửi lại mã" (60 giây), để app đếm ngược "Gửi lại mã sau 00:45".
 */
public record RegisterResponse(String email, boolean verificationRequired,
                               long codeExpiresInSeconds, long resendAfterSeconds) {
}

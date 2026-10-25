package com.pairup.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Kết quả ĐĂNG KÝ. Chưa có token: tài khoản đang chờ xác nhận email, app phải chuyển sang màn nhập mã.
 * - email                : email vừa đăng ký (đã chuẩn hóa chữ thường), app dùng lại ở màn nhập mã.
 * - verificationRequired : luôn true (tài khoản phải xác nhận email mới đăng nhập được).
 * - codeExpiresInSeconds : mã sống bao lâu (600 giây) để app hiển thị.
 * - resendAfterSeconds   : bao lâu nữa mới được bấm "Gửi lại mã" (60 giây), để app đếm ngược "Gửi lại mã sau 00:45".
 */
public record RegisterResponse(
        @Schema(description = "Email vừa đăng ký, đã chuẩn hóa thành chữ thường. Dùng lại ở màn nhập mã.", example = "an.nguyen@gmail.com")
        String email,
        @Schema(description = "Luôn true: phải xác nhận email mới đăng nhập được.", example = "true")
        boolean verificationRequired,
        @Schema(description = "Mã sống bao nhiêu giây (600).", example = "600")
        long codeExpiresInSeconds,
        @Schema(description = "Bao nhiêu giây nữa mới được bấm Gửi lại mã (60). Dùng để đếm ngược.", example = "60")
        long resendAfterSeconds) {
}

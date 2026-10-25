package com.pairup.auth.controller;

import com.pairup.auth.dto.EmailRequest;
import com.pairup.auth.dto.ResetPasswordRequest;
import com.pairup.auth.dto.ResetTokenResponse;
import com.pairup.auth.dto.VerifyResetCodeRequest;
import com.pairup.auth.service.PasswordResetService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * API QUÊN MẬT KHẨU, ba bước khớp ba màn giao diện. KHÔNG cần đăng nhập (người dùng đang quên mật khẩu);
 * đã được mở trong SecurityConfig (permitAll). Chi tiết từng bước ở PasswordResetService.
 */
@RestController
@RequestMapping("/api/auth")
public class PasswordResetController {

    private final PasswordResetService resetService;

    public PasswordResetController(PasswordResetService resetService) {
        this.resetService = resetService;
    }

    /**
     * BƯỚC 1, màn "Quên mật khẩu": nhập email. Luồng: kiểm tra giới hạn gửi, nếu email thuộc tài khoản đã xác nhận
     * thì cấp mã 6 số và gửi email. LUÔN trả 204 dù email có tài khoản hay không (chống dò email).
     * Lỗi: 400 (email sai định dạng), 429 (gửi quá nhanh).
     */
    @PostMapping("/forgot-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void forgotPassword(@Valid @RequestBody EmailRequest request, HttpServletRequest http) {
        resetService.forgotPassword(request.email(), http.getRemoteAddr());
    }

    /**
     * BƯỚC 2, màn "Kiểm tra email": nhập mã 6 số. Luồng: kiểm tra mã (5 lần sai thì mã bị hủy), đúng thì trả
     * resetToken dùng một lần, sống 10 phút. App giữ resetToken trong bộ nhớ để dùng ở bước 3.
     * Lỗi: 400 INVALID_CODE (mã sai, hết hạn, đã dùng, hoặc email không hợp lệ: cùng một thông báo), 429.
     */
    @PostMapping("/verify-reset-code")
    public ResetTokenResponse verifyResetCode(@Valid @RequestBody VerifyResetCodeRequest request,
                                              HttpServletRequest http) {
        return resetService.verifyResetCode(request, http.getRemoteAddr());
    }

    /**
     * BƯỚC 3, màn "Đặt mật khẩu mới": gửi resetToken và mật khẩu mới. Luồng: dùng resetToken (một lần), lưu mật khẩu
     * mới, đăng xuất MỌI thiết bị. Trả 204; app đưa người dùng về màn đăng nhập.
     * Lỗi: 400 (mật khẩu yếu hoặc resetToken không hợp lệ/hết hạn/đã dùng), 429.
     */
    @PostMapping("/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@Valid @RequestBody ResetPasswordRequest request, HttpServletRequest http) {
        resetService.resetPassword(request, http.getRemoteAddr());
    }
}

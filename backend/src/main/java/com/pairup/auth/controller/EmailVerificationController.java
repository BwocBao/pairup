package com.pairup.auth.controller;

import com.pairup.auth.dto.AuthResponse;
import com.pairup.auth.dto.EmailRequest;
import com.pairup.auth.dto.VerifyEmailRequest;
import com.pairup.auth.service.EmailVerificationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * API xác nhận email sau khi đăng ký. KHÔNG cần đăng nhập (người dùng chưa đăng nhập được vì chưa xác nhận);
 * đã được mở trong SecurityConfig (permitAll).
 */
@RestController
@RequestMapping("/api/auth")
public class EmailVerificationController {

    private final EmailVerificationService verificationService;

    public EmailVerificationController(EmailVerificationService verificationService) {
        this.verificationService = verificationService;
    }

    /**
     * NHẬP MÃ XÁC NHẬN EMAIL. Luồng:
     * 1. Spring đọc JSON (email, code đúng 6 chữ số, deviceName tùy chọn) và kiểm tra hình thức. Sai thì 400.
     * 2. EmailVerificationService: giới hạn theo IP, kiểm tra mã (tối đa 5 lần sai mỗi mã, mã sống 10 phút, dùng
     *    một lần), đánh dấu email đã xác nhận.
     * 3. Trả 200 và AuthResponse (token như đăng nhập): người dùng vào app luôn, không phải đăng nhập lại.
     * Lỗi: 400 INVALID_CODE (mã sai, hết hạn, đã dùng, hoặc email không cần xác nhận: cùng một thông báo),
     * 429 (nhập quá nhiều).
     */
    @PostMapping("/verify-email")
    public AuthResponse verifyEmail(@Valid @RequestBody VerifyEmailRequest request, HttpServletRequest http) {
        return verificationService.verifyEmail(request, http.getRemoteAddr());
    }

    /**
     * GỬI LẠI MÃ XÁC NHẬN ("Gửi lại mã"). Luồng: kiểm tra giới hạn gửi (cách nhau 60 giây, 3 mã/giờ/email,
     * 10 mã/giờ/IP), nếu có tài khoản CHƯA xác nhận thì cấp mã mới (mã cũ hết tác dụng) và gửi email.
     * LUÔN trả 204 (không nội dung) dù email có tài khoản hay không, để không lộ email nào đã đăng ký.
     * Lỗi: 400 (email sai định dạng), 429 (gửi quá nhanh).
     */
    @PostMapping("/resend-verification")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resend(@Valid @RequestBody EmailRequest request, HttpServletRequest http) {
        verificationService.resend(request.email(), http.getRemoteAddr());
    }
}

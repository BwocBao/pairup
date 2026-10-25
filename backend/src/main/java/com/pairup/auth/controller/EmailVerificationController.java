package com.pairup.auth.controller;

import com.pairup.auth.dto.AuthResponse;
import com.pairup.auth.dto.EmailRequest;
import com.pairup.auth.dto.VerifyEmailRequest;
import com.pairup.auth.service.EmailVerificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "2. Xác nhận email",
        description = "Nhập mã 6 số gửi qua email sau khi đăng ký. Hai API này KHÔNG cần đăng nhập.")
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
    @Operation(summary = "Nhập mã xác nhận email", description = """
            **Khi nào gọi:** màn nhập mã 6 số ngay sau Đăng ký (hoặc sau khi đăng nhập bị `EMAIL_NOT_VERIFIED`).

            **Gửi:** `email`, `code` (đúng 6 chữ số). Tùy chọn `deviceName`.

            **Nhận:** giống đăng nhập (`accessToken`, `refreshToken`, `user`). **Người dùng vào app luôn, không phải đăng nhập lại.**

            **Quy tắc mã:** sống 10 phút, dùng một lần, nhập sai 5 lần thì mã bị hủy và phải bấm Gửi lại mã. Chỉ mã mới nhất còn hiệu lực.

            **Lỗi `INVALID_CODE`:** server dùng chung một thông báo cho mã sai, hết hạn, đã dùng, hoặc email không tồn tại. App hiện
            Mã không đúng hoặc đã hết hạn, cho nhập lại hoặc gửi lại mã.
            """)
    @SecurityRequirements
    @ApiResponse(responseCode = "200", description = "Xác nhận thành công và đã đăng nhập, trả token.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR` (mã không đủ 6 chữ số) hoặc `INVALID_CODE` (mã sai, hết hạn, đã dùng).")
    @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`: nhập mã quá nhiều từ một mạng.")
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
    @Operation(summary = "Gửi lại mã xác nhận email", description = """
            **Khi nào gọi:** nút Gửi lại mã. Cho bấm sau `resendAfterSeconds` giây kể từ lần gửi trước.

            **Gửi:** `email`.

            **Nhận:** luôn `204`, dù email có tài khoản hay không (để không lộ email nào đã đăng ký). App luôn hiện
            Nếu email đúng, mã mới đã được gửi.

            **Quy tắc:** hai lần gửi cách nhau ít nhất 60 giây; tối đa 3 mã mỗi giờ cho một email. Mã mới làm mã cũ hết tác dụng.
            """)
    @SecurityRequirements
    @ApiResponse(responseCode = "204", description = "Đã xử lý (không cho biết email có tồn tại hay không).")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: email sai định dạng.")
    @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`: bấm gửi lại quá nhanh hoặc quá 3 mã mỗi giờ.")
    @PostMapping("/resend-verification")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resend(@Valid @RequestBody EmailRequest request, HttpServletRequest http) {
        verificationService.resend(request.email(), http.getRemoteAddr());
    }
}

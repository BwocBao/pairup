package com.pairup.auth.controller;

import com.pairup.auth.dto.EmailRequest;
import com.pairup.auth.dto.ResetPasswordRequest;
import com.pairup.auth.dto.ResetTokenResponse;
import com.pairup.auth.dto.VerifyResetCodeRequest;
import com.pairup.auth.service.PasswordResetService;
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
 * API QUÊN MẬT KHẨU, ba bước khớp ba màn giao diện. KHÔNG cần đăng nhập (người dùng đang quên mật khẩu);
 * đã được mở trong SecurityConfig (permitAll). Chi tiết từng bước ở PasswordResetService.
 */
@Tag(name = "3. Quên mật khẩu",
        description = "Ba bước khớp ba màn: Quên mật khẩu (nhập email), Kiểm tra email (nhập mã), Đặt mật khẩu mới. Cả ba API KHÔNG cần đăng nhập.")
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
    @Operation(summary = "Bước 1/3: xin mã đặt lại mật khẩu", description = """
            **Khi nào gọi:** màn Quên mật khẩu, người dùng nhập email rồi bấm Gửi mã.

            **Gửi:** `email`.

            **Nhận:** luôn `204`, dù email có tài khoản hay không (không lộ email nào đã đăng ký). Chỉ tài khoản đã xác nhận email
            mới thật sự nhận được mã 6 số.

            **App làm tiếp:** chuyển sang màn Kiểm tra email (nhập mã) và gọi `POST /api/auth/verify-reset-code`.
            """)
    @SecurityRequirements
    @ApiResponse(responseCode = "204", description = "Đã xử lý (không cho biết email có tồn tại hay không).")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: email sai định dạng.")
    @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`: xin mã quá nhanh hoặc quá nhiều (60 giây một lần, 3 mã mỗi giờ cho một email).")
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
    @Operation(summary = "Bước 2/3: nhập mã, nhận resetToken", description = """
            **Khi nào gọi:** màn Kiểm tra email, người dùng nhập mã 6 số nhận qua email.

            **Gửi:** `email`, `code` (đúng 6 chữ số).

            **Nhận:** `resetToken` (dùng một lần, sống `expiresInSeconds` = 600 giây). App **giữ resetToken trong bộ nhớ** (không cần lưu
            lâu dài) để dùng ở bước 3. Hết hạn thì người dùng phải xin mã lại từ bước 1.

            **Quy tắc mã:** sống 10 phút, dùng một lần, sai 5 lần thì mã bị hủy.
            `INVALID_CODE` dùng chung cho mọi lý do (sai mã, hết hạn, đã dùng, email không hợp lệ).
            """)
    @SecurityRequirements
    @ApiResponse(responseCode = "200", description = "Mã đúng, trả `resetToken` để sang bước 3.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR` (mã không đủ 6 chữ số) hoặc `INVALID_CODE`.")
    @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`: nhập mã quá nhiều từ một mạng.")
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
    @Operation(summary = "Bước 3/3: đặt mật khẩu mới", description = """
            **Khi nào gọi:** màn Đặt mật khẩu mới.

            **Gửi:** `resetToken` (nhận ở bước 2) và `newPassword` (8 đến 72 ký tự, có chữ hoa, chữ thường và chữ số, **và khác mật khẩu hiện tại**).
            Mật khẩu trùng mật khẩu cũ bị từ chối `400 VALIDATION_ERROR` nhưng `resetToken` **còn nguyên**: cho người dùng nhập mật khẩu khác ngay, không phải xin mã lại.

            **Nhận:** `204`, không có token. **Mọi thiết bị đang đăng nhập của tài khoản bị đăng xuất.**

            **App làm tiếp:** đưa người dùng về màn Đăng nhập để đăng nhập bằng mật khẩu mới.
            Nếu `resetToken` không còn hợp lệ (`INVALID_CODE`), báo hết hạn và cho làm lại từ bước 1.
            """)
    @SecurityRequirements
    @ApiResponse(responseCode = "204", description = "Đã đặt mật khẩu mới. Mọi phiên đăng nhập cũ đã bị đăng xuất.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR` (mật khẩu yếu, hoặc trùng mật khẩu hiện tại: token còn nguyên) hoặc `INVALID_CODE` (resetToken sai, hết hạn hoặc đã dùng).")
    @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`: thử quá nhiều từ một mạng.")
    @PostMapping("/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@Valid @RequestBody ResetPasswordRequest request, HttpServletRequest http) {
        resetService.resetPassword(request, http.getRemoteAddr());
    }
}

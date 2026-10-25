package com.pairup.auth.controller;

import com.pairup.auth.dto.AuthResponse;
import com.pairup.auth.dto.LoginRequest;
import com.pairup.auth.dto.RefreshRequest;
import com.pairup.auth.dto.RegisterRequest;
import com.pairup.auth.dto.RegisterResponse;
import com.pairup.auth.service.AuthService;
import com.pairup.common.security.AuthPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 *
 * Đường dẫn               Cần đăng nhập?           Mô tả
 * POST /api/auth/register   không            tạo tài khoản (chưa xác nhận email), gửi mã 6 số
 * POST /api/auth/login      không            đổi email + mật khẩu lấy access token và refresh token
 * POST /api/auth/refresh    không            đổi refresh token cũ lấy cặp token mới (xoay vòng)
 * POST /api/auth/logout      có              đăng xuất thiết bị đang dùng
 * POST /api/auth/logout-all  có              đăng xuất mọi thiết bị
 *
 * Đường nào "không cần đăng nhập" đã được mở trong SecurityConfig (permitAll).
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /**
     * ĐĂNG KÝ. Luồng:
     * 1. Spring đọc JSON thành RegisterRequest và chạy các kiểm tra (@NotBlank, @Email, @Pattern...).
     *    Sai thì ném MethodArgumentNotValidException, GlobalExceptionHandler trả 400 kèm "details".
     * 2. AuthService.register: chuẩn hóa email, kiểm tra trùng, kiểm tra mục tiêu/số phút, băm mật khẩu bằng
     *    BCrypt, lưu tài khoản ở trạng thái CHƯA xác nhận email, cấp mã 6 số và gửi email.
     * 3. Trả 201 và RegisterResponse (email, thời hạn mã, thời gian chờ gửi lại). CHƯA có token: app chuyển
     *    sang màn nhập mã, gọi POST /api/auth/verify-email để xác nhận và vào app (xem EmailVerificationController).
     * Lỗi có thể gặp: 400 (dữ liệu sai), 409 EMAIL_TAKEN (email đã thuộc tài khoản đã xác nhận), 429 (đăng ký
     * quá nhanh từ một IP, hoặc xin mã quá dày cho một email).
     * Địa chỉ IP (http.getRemoteAddr) được truyền xuống để AuthService giới hạn tần suất theo IP.
     */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public RegisterResponse register(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
        return authService.register(request, http.getRemoteAddr());
    }

    /**
     * ĐĂNG NHẬP. Luồng:
     * 1. Spring đọc JSON thành LoginRequest (email, password, deviceName tùy chọn) và kiểm tra không rỗng.
     * 2. AuthService.login: tìm user, so mật khẩu bằng BCrypt, kiểm tra tài khoản có bị khóa và email đã xác nhận chưa.
     * 3. Đúng thì tạo một "họ" mới (một thiết bị), cấp refresh token đầu tiên và access token JWT.
     * 4. Trả 200 và AuthResponse {accessToken, expiresIn, refreshToken, user}.
     *    App lưu cả hai token; mỗi lần gọi API cần đăng nhập thì gửi header "Authorization: Bearer <accessToken>".
     * Lỗi có thể gặp: 401 INVALID_CREDENTIALS (sai email hoặc mật khẩu, cùng một thông báo), 403 ACCOUNT_BANNED,
     * 403 EMAIL_NOT_VERIFIED (app chuyển sang màn nhập mã xác nhận), 429 (thử đăng nhập quá nhiều lần trong
     * 15 phút, tính theo IP và theo email).
     */
    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        return authService.login(request, http.getRemoteAddr());
    }

    /**
     * LÀM MỚI TOKEN. App gọi khi access token (15 phút) hết hạn. Luồng:
     * 1. App gửi refreshToken (chuỗi gốc nhận được lúc login hoặc lần refresh trước).
     * 2. AuthService.refresh gọi RefreshTokenService.rotate: băm token, tìm trong CSDL, kiểm tra
     *    còn hạn/chưa thu hồi/không bị dùng lại, rồi cấp refresh token MỚI cùng "họ".
     * 3. Trả AuthResponse gồm access token mới + refresh token mới. App PHẢI thay token cũ bằng token mới.
     * Lỗi có thể gặp: 401 INVALID_REFRESH, 401 REFRESH_REUSED (phát hiện dùng lại, cả họ bị thu hồi),
     * 403 ACCOUNT_BANNED, 429 (làm mới quá nhiều lần mỗi phút từ một IP).
     */
    @PostMapping("/refresh")
    public AuthResponse refresh(@Valid @RequestBody RefreshRequest request, HttpServletRequest http) {
        return authService.refresh(request, http.getRemoteAddr());
    }

    /**
     * ĐĂNG XUẤT THIẾT BỊ NÀY. Cần Authorization: Bearer (JwtAuthFilter đọc token, đặt AuthPrincipal
     * vào đây qua @AuthenticationPrincipal). Luồng: lấy "họ" (familyId) từ access token, thu hồi toàn
     * bộ refresh token của họ đó (CSDL) và ghi họ vào danh sách đen Redis, nên chính access token này cũng
     * bị từ chối ngay ở yêu cầu sau. Thiết bị khác của cùng người KHÔNG bị ảnh hưởng. Trả 204 (không nội dung).
     */
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@AuthenticationPrincipal AuthPrincipal principal) {
        authService.logout(principal);
    }

    /**
     * ĐĂNG XUẤT MỌI THIẾT BỊ. Luồng: lấy userId từ access token (KHÔNG lấy từ dữ liệu client gửi lên,
     * để không ai đăng xuất hộ người khác), thu hồi mọi refresh token của người đó (CSDL) và ghi mốc thời gian
     * vào Redis để mọi access token cấp trước giờ này (ở mọi thiết bị) bị từ chối ngay.
     */
    @PostMapping("/logout-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logoutAll(@AuthenticationPrincipal AuthPrincipal principal) {
        authService.logoutAll(principal.userId());
    }
}
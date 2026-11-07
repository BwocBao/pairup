package com.pairup.admin.auth;

import com.pairup.admin.auth.dto.AdminSessionResponse;
import com.pairup.auth.dto.LoginRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Đăng nhập, làm mới và đăng xuất của web admin. Refresh token nằm trong cookie {@value #COOKIE} với các thuộc tính:
 *  - HttpOnly: mã JavaScript của trang không đọc được (chống đánh cắp token qua XSS);
 *  - SameSite=Strict: trình duyệt chỉ gửi cookie khi yêu cầu xuất phát từ chính trang admin (chống CSRF);
 *  - Path=/api/admin/auth: chỉ gửi tới ba API này, không đi kèm các yêu cầu khác;
 *  - Secure: chỉ gửi qua HTTPS, bật bằng ADMIN_COOKIE_SECURE=true khi chạy thật (HTTP thường khi phát triển).
 * Cookie sống {@code pairup.admin.cookie-max-age} (mặc định 12 giờ) kể từ lần đăng nhập hoặc làm mới gần nhất.
 */
@Tag(name = "9. Quản trị (admin)", description = "API của web admin, chỉ tài khoản có role ADMIN dùng được: đăng nhập, người dùng, báo cáo, phiên, nhật ký, góp ý, số liệu.")
@RestController
@RequestMapping("/api/admin/auth")
public class AdminAuthController {

    static final String COOKIE = "pairup_admin_refresh";
    private static final String COOKIE_PATH = "/api/admin/auth";

    private final AdminAuthService service;
    private final boolean cookieSecure;
    private final Duration cookieMaxAge;

    public AdminAuthController(AdminAuthService service,
                               @Value("${pairup.admin.cookie-secure:false}") boolean cookieSecure,
                               @Value("${pairup.admin.cookie-max-age:PT12H}") Duration cookieMaxAge) {
        this.service = service;
        this.cookieSecure = cookieSecure;
        this.cookieMaxAge = cookieMaxAge;
    }

    @Operation(summary = "Đăng nhập web admin", description = """
            **Khi nào gọi:** trang đăng nhập của web admin. Không cần `Authorization`.

            **Gửi:** `email`, `password` của tài khoản có role ADMIN (tạo từ biến môi trường `ADMIN_EMAIL`, `ADMIN_PASSWORD` lúc khởi động server).

            **Kết quả:** `accessToken` (15 phút) trong nội dung, giữ trong **bộ nhớ** của trang. Refresh token đặt vào cookie `HttpOnly` (`pairup_admin_refresh`),
            trang không đọc được; khi `accessToken` hết hạn gọi `POST /api/admin/auth/refresh`.

            Người dùng thường nhập đúng mật khẩu vẫn nhận `401 INVALID_CREDENTIALS` giống sai mật khẩu (không tiết lộ email nào là admin).
            Giới hạn như đăng nhập app: 10 lần mỗi 15 phút cho một email, 30 lần cho một mạng.
            """)
    @ApiResponse(responseCode = "200", description = "Đăng nhập thành công, kèm cookie refresh.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: thiếu email hoặc mật khẩu.")
    @ApiResponse(responseCode = "401", description = "`INVALID_CREDENTIALS`: sai email, sai mật khẩu hoặc không phải tài khoản admin.")
    @ApiResponse(responseCode = "403", description = "`ACCOUNT_BANNED`: tài khoản bị khóa.")
    @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`: thử quá nhiều lần.")
    @SecurityRequirements
    @PostMapping("/login")
    public AdminSessionResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http, HttpServletResponse response) {
        AdminAuthService.Result result = service.login(request, http.getRemoteAddr());
        setRefreshCookie(response, result.refreshToken());
        return result.body();
    }

    @Operation(summary = "Làm mới phiên web admin", description = """
            **Khi nào gọi:** khi `accessToken` hết hạn (gặp `401`) hoặc khi mở lại trang admin mà chưa có token trong bộ nhớ. Không cần `Authorization`,
            nhưng trình duyệt phải gửi cookie `pairup_admin_refresh` (gọi bằng `fetch` với `credentials: "include"`).

            **Kết quả:** `accessToken` mới và cookie refresh mới (token cũ bị đổi, xoay vòng như app). Cookie không có, hết hạn hoặc đã bị thu hồi thì `401 INVALID_REFRESH`:
            đưa người dùng về trang đăng nhập. Dùng lại token cũ ngoài thời gian ân hạn sẽ thu hồi cả phiên.
            """)
    @ApiResponse(responseCode = "200", description = "Phiên mới, kèm cookie refresh mới.")
    @ApiResponse(responseCode = "401", description = "`INVALID_REFRESH` hoặc `REFRESH_REUSED`: không có cookie, token hết hạn, đã thu hồi hoặc bị dùng lại.")
    @ApiResponse(responseCode = "403", description = "`ACCOUNT_BANNED`: tài khoản bị khóa.")
    @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`: làm mới quá nhiều lần mỗi phút.")
    @SecurityRequirements
    @PostMapping("/refresh")
    public AdminSessionResponse refresh(@CookieValue(name = COOKIE, required = false) String refreshCookie,
                                        HttpServletRequest http, HttpServletResponse response) {
        AdminAuthService.Result result = service.refresh(refreshCookie, http.getRemoteAddr());
        setRefreshCookie(response, result.refreshToken());
        return result.body();
    }

    @Operation(summary = "Đăng xuất web admin", description = """
            **Khi nào gọi:** nút Đăng xuất của web admin. Không cần `Authorization`; trình duyệt gửi cookie `pairup_admin_refresh` (gọi bằng `fetch` với `credentials: "include"`).

            **Kết quả:** `204`. Phiên bị thu hồi (refresh token hết dùng được, access token đang cầm cũng bị chặn ngay) và cookie bị xóa. Không có cookie vẫn `204`
            (đăng xuất lặp lại vô hại).
            """)
    @ApiResponse(responseCode = "204", description = "Đã đăng xuất, cookie đã xóa.")
    @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`: giới hạn tần suất chung của server.")
    @SecurityRequirements
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@CookieValue(name = COOKIE, required = false) String refreshCookie, HttpServletResponse response) {
        service.logout(refreshCookie);
        response.addHeader(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO).toString());
    }

    private void setRefreshCookie(HttpServletResponse response, String refreshToken) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookie(refreshToken, cookieMaxAge).toString());
    }

    private ResponseCookie cookie(String value, Duration maxAge) {
        return ResponseCookie.from(COOKIE, value)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Strict")
                .path(COOKIE_PATH)
                .maxAge(maxAge)
                .build();
    }
}

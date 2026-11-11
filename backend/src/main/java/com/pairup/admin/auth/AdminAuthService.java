package com.pairup.admin.auth;

import com.pairup.admin.auth.dto.AdminProfileResponse;
import com.pairup.admin.auth.dto.AdminSessionResponse;
import com.pairup.auth.dto.AuthResponse;
import com.pairup.common.log.EventLog;
import com.pairup.auth.dto.LoginRequest;
import com.pairup.auth.service.AuthService;
import com.pairup.auth.service.RefreshTokenService;
import com.pairup.auth.service.SessionIssuer;
import com.pairup.common.error.ApiException;
import com.pairup.common.ratelimit.RateLimiter;
import com.pairup.common.security.JwtService;
import com.pairup.user.entity.User;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Đăng nhập của web admin. Dùng CHUNG cơ chế token với app (access token 15 phút, refresh token xoay vòng, thu hồi theo họ), chỉ khác hai điều:
 * chỉ tài khoản có role ADMIN vào được, và refresh token không trả trong nội dung mà nằm trong cookie HttpOnly (xem AdminAuthController), để mã JavaScript
 * của trang web không đọc được nó (chống đánh cắp token qua lỗi XSS).
 */
@Service
public class AdminAuthService {

    public static final String ADMIN = "ADMIN";

    /** Kết quả cho controller: phần trả về cho trình duyệt và refresh token để đặt vào cookie. */
    public record Result(AdminSessionResponse body, String refreshToken) {
    }

    private final AuthService auth;
    private final SessionIssuer sessions;
    private final RefreshTokenService refreshTokens;
    private final JwtService jwt;
    private final RateLimiter rateLimiter;

    @Value("${pairup.rate-limit.refresh-per-minute}") private int refreshPerMinute;

    public AdminAuthService(AuthService auth, SessionIssuer sessions, RefreshTokenService refreshTokens, JwtService jwt, RateLimiter rateLimiter) {
        this.auth = auth;
        this.sessions = sessions;
        this.refreshTokens = refreshTokens;
        this.jwt = jwt;
        this.rateLimiter = rateLimiter;
    }

    /**
     * ĐĂNG NHẬP ADMIN. Kiểm tra email và mật khẩu như đăng nhập thường (giới hạn tần suất, so mật khẩu chống đo thời gian, chặn tài khoản bị khóa), rồi
     * chỉ cho qua nếu là ADMIN. Người dùng thường nhập đúng mật khẩu vẫn nhận CÙNG lỗi 401 INVALID_CREDENTIALS như sai mật khẩu, để không tiết lộ
     * email nào là admin.
     */
    public Result login(LoginRequest req, String ip) {
        User user = auth.authenticate(req, ip);
        if (!ADMIN.equals(user.getRole())) {
            EventLog.warn("admin.login.denied", "userId", user.getId(), "reason", "NOT_ADMIN");   // người thường thử vào web admin (chỉ ghi log, người gọi vẫn nhận lỗi chung)
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Email hoặc mật khẩu không đúng");
        }
        String device = req.deviceName() == null || req.deviceName().isBlank() ? "Web admin" : req.deviceName();
        AuthResponse session = sessions.start(user, device);
        EventLog.info("admin.login.success", "userId", user.getId());
        return new Result(body(session.accessToken(), session.expiresIn(), user), session.refreshToken());
    }

    /**
     * LÀM MỚI PHIÊN từ refresh token trong cookie. Xoay vòng token như app (dùng lại token cũ ngoài ân hạn thì thu hồi cả họ). Nếu tài khoản không còn là
     * ADMIN (bị hạ quyền) thì thu hồi họ này và từ chối. Có giới hạn tần suất theo IP như làm mới token của app.
     */
    public Result refresh(String rawToken, String ip) {
        rateLimiter.check("rl:admin-refresh:ip:" + ip, refreshPerMinute, Duration.ofMinutes(1));
        if (rawToken == null || rawToken.isBlank()) {
            throw invalidRefresh();
        }
        RefreshTokenService.Rotation r = refreshTokens.rotate(rawToken);
        if (!ADMIN.equals(r.user().getRole())) {
            refreshTokens.revokeFamily(r.familyId());
            throw invalidRefresh();
        }
        return new Result(body(jwt.generateAccessToken(r.user(), r.familyId()), jwt.accessTtlSeconds(), r.user()), r.refreshToken());
    }

    /** ĐĂNG XUẤT: thu hồi họ của refresh token trong cookie (kèm chặn access token ngay). Không có cookie hoặc token lạ thì bỏ qua. */
    public void logout(String rawToken) {
        if (rawToken != null && !rawToken.isBlank()) {
            refreshTokens.revokeByRawToken(rawToken);
        }
    }

    private static AdminSessionResponse body(String accessToken, long expiresIn, User user) {
        return new AdminSessionResponse(accessToken, expiresIn, new AdminProfileResponse(user.getId(), user.getEmail(), user.getDisplayName()));
    }

    private static ApiException invalidRefresh() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH", "Phiên đăng nhập không hợp lệ hoặc đã hết hạn");
    }
}

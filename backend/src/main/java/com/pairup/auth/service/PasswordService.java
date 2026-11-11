package com.pairup.auth.service;

import com.pairup.auth.dto.AuthResponse;
import com.pairup.auth.dto.ChangePasswordRequest;
import com.pairup.common.error.ApiException;
import com.pairup.common.log.EventLog;
import com.pairup.common.ratelimit.RateLimiter;
import com.pairup.user.entity.User;
import com.pairup.user.repository.UserRepository;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Nghiệp vụ mật khẩu của người ĐÃ đăng nhập: đổi mật khẩu. Controller tương ứng là PasswordController
 * (auth/controller). Trường hợp người dùng QUÊN mật khẩu (chưa đăng nhập được) nằm ở PasswordResetService.
 */
@Service
public class PasswordService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokens;
    private final SessionIssuer sessions;
    private final RateLimiter rateLimiter;

    // Ngưỡng giới hạn tần suất, đọc từ application.yaml (pairup.rate-limit.change-password-per-15m)
    @Value("${pairup.rate-limit.change-password-per-15m}") private int changePasswordPer15m;

    public PasswordService(UserRepository users, PasswordEncoder passwordEncoder,
                           RefreshTokenService refreshTokens, SessionIssuer sessions, RateLimiter rateLimiter) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokens = refreshTokens;
        this.sessions = sessions;
        this.rateLimiter = rateLimiter;
    }

    /**
     * ĐỔI MẬT KHẨU. Các bước:
     * 0. Giới hạn tần suất THEO NGƯỜI DÙNG (mặc định 5 lần/15 phút). Nếu không, ai cầm được access token (điện
     *    thoại đang mở khóa) có thể thử mật khẩu hiện tại hàng nghìn lần qua API này.
     * 1. Tìm người dùng theo id lấy từ TOKEN.
     * 2. Kiểm tra mật khẩu hiện tại bằng BCrypt. Sai thì 400 INVALID_CURRENT_PASSWORD.
     * 3. Mật khẩu mới phải KHÁC mật khẩu cũ (so bản băm bằng matches, vì không thể so chữ gốc).
     * 4. Lưu bản băm mới.
     * 5. ĐĂNG XUẤT MỌI THIẾT BỊ: nếu mật khẩu bị lộ thì kẻ xấu có thể đã đăng nhập ở thiết bị khác, nên thu hồi hết
     *    refresh token (CSDL) và mốc "mọi access token cấp trước giờ này đều vô hiệu" (Redis).
     * 6. Cấp một PHIÊN MỚI cho thiết bị đang dùng (như đăng nhập), để người dùng không bị văng ra khỏi chính
     *    thiết bị vừa đổi mật khẩu. App phải thay token cũ bằng token trong phản hồi này.
     * Các bước 4 đến 6 nằm trong MỘT giao dịch (@Transactional): lỗi giữa chừng thì mật khẩu không đổi.
     */
    @Transactional
    public AuthResponse changePassword(Long userId, ChangePasswordRequest req) {
        rateLimiter.check("rl:changepw:user:" + userId, changePasswordPer15m, Duration.ofMinutes(15));

        User user = users.findById(userId).orElseThrow(() ->
                new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Tài khoản không tồn tại"));

        if (!passwordEncoder.matches(req.currentPassword(), user.getPasswordHash())) {
            EventLog.warn("auth.password.change_failed", "reason", "wrong_current_password", "userId", userId);
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CURRENT_PASSWORD", "Mật khẩu hiện tại không đúng");
        }
        if (passwordEncoder.matches(req.newPassword(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Mật khẩu mới phải khác mật khẩu cũ");
        }

        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        refreshTokens.revokeAllOfUser(userId);          // đăng xuất MỌI thiết bị (CSDL + Redis)

        AuthResponse session = sessions.start(user, req.deviceName());  // phiên mới cho thiết bị đang dùng
        EventLog.info("auth.password.changed", "userId", userId);
        return session;
    }
}

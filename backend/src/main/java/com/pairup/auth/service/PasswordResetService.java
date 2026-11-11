package com.pairup.auth.service;

import com.pairup.auth.dto.ResetPasswordRequest;
import com.pairup.common.log.EventLog;
import com.pairup.auth.dto.ResetTokenResponse;
import com.pairup.auth.dto.VerifyResetCodeRequest;
import com.pairup.auth.entity.EmailCode;
import com.pairup.auth.entity.EmailCode.Purpose;
import com.pairup.common.error.ApiException;
import com.pairup.user.entity.User;
import com.pairup.user.repository.UserRepository;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * QUÊN MẬT KHẨU, ba bước khớp ba màn trong giao diện:
 *   1. forgotPassword   : nhập email, nhận mã 6 số qua email           (màn "Quên mật khẩu")
 *   2. verifyResetCode  : nhập mã, nhận resetToken                      (màn "Kiểm tra email")
 *   3. resetPassword    : dùng resetToken đặt mật khẩu mới              (màn "Đặt mật khẩu mới")
 * Vì sao cần resetToken mà không gửi thẳng "email + mã + mật khẩu mới" ở một bước: giao diện kiểm tra mã ở màn
 * riêng TRƯỚC khi cho nhập mật khẩu mới, nên cần một bằng chứng "đã nhập đúng mã" để mang sang bước ba.
 */
@Service
public class PasswordResetService {

    private final UserRepository users;
    private final EmailCodeService emailCodes;
    private final RefreshTokenService refreshTokens;
    private final PasswordEncoder passwordEncoder;

    public PasswordResetService(UserRepository users, EmailCodeService emailCodes,
                                RefreshTokenService refreshTokens, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.emailCodes = emailCodes;
        this.refreshTokens = refreshTokens;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * BƯỚC 1: XIN MÃ. Các bước:
     * 1. Kiểm tra giới hạn gửi TRƯỚC khi tra cơ sở dữ liệu (xem EmailCodeService.checkSendLimits), để việc bị chặn
     *    hay không không phụ thuộc email có tồn tại.
     * 2. Chỉ tài khoản ĐÃ xác nhận email mới được cấp mã. Không có tài khoản, hoặc chưa xác nhận: im lặng.
     *    API luôn trả cùng một kết quả (204), kẻ xấu không dò được email nào đã đăng ký.
     */
    @Transactional
    public void forgotPassword(String rawEmail, String ip) {
        String email = rawEmail.trim().toLowerCase(Locale.ROOT);
        emailCodes.checkSendLimits(email, ip, Purpose.RESET_PASSWORD);
        users.findByEmail(email)
                .filter(User::isEmailVerified)
                .ifPresent(u -> {
                    emailCodes.issue(u, Purpose.RESET_PASSWORD);
                    EventLog.info("auth.password.reset_requested", "userId", u.getId());
                });
    }

    /**
     * BƯỚC 2: NHẬP MÃ. Các bước:
     * 0. Giới hạn số lần nhập theo IP.
     * 1. Tìm tài khoản đã xác nhận theo email; không có thì báo cùng lỗi INVALID_CODE như nhập sai.
     * 2. Kiểm tra mã (đúng thì mã bị đánh dấu đã dùng; sai thì tăng số lần sai, đủ 5 lần thì hủy mã).
     * 3. Đúng thì cấp resetToken dùng một lần, sống 10 phút.
     * noRollbackFor: giữ lại việc đếm lần nhập sai (xem EmailCodeService.verify).
     */
    @Transactional(noRollbackFor = ApiException.class)
    public ResetTokenResponse verifyResetCode(VerifyResetCodeRequest req, String ip) {
        emailCodes.checkVerifyLimit(ip);
        String email = req.email().trim().toLowerCase(Locale.ROOT);

        User user = users.findByEmail(email)
                .filter(User::isEmailVerified)
                .orElseThrow(EmailCodeService::invalidCode);

        EmailCode ec = emailCodes.verify(user, Purpose.RESET_PASSWORD, req.code());
        String token = emailCodes.attachResetToken(ec);
        return new ResetTokenResponse(token, emailCodes.resetTokenTtlSeconds());
    }

    /**
     * BƯỚC 3: ĐẶT MẬT KHẨU MỚI. Các bước:
     * 0. Giới hạn theo IP.
     * 1. Xem resetToken (EmailCodeService.peekResetToken, chưa đốt): token sai, hết hạn hoặc đã dùng thì INVALID_CODE.
     * 2. Mật khẩu mới phải KHÁC mật khẩu hiện tại (so bản băm bằng matches), như màn Đổi mật khẩu. Trùng thì 400 VALIDATION_ERROR và token
     *    VẪN CÒN: người dùng gõ mật khẩu khác ngay, không phải xin mã lại.
     * 3. Dùng resetToken (consumeResetToken): token bị xóa ngay nên không dùng lại được.
     * 4. Lưu mật khẩu mới (băm BCrypt).
     * 5. ĐĂNG XUẤT MỌI THIẾT BỊ: người quên mật khẩu có thể đã bị người khác biết mật khẩu cũ, nên mọi phiên đăng
     *    nhập cũ (refresh token trong CSDL, access token qua Redis) đều bị thu hồi. Người dùng đăng nhập lại.
     * Tài khoản bị khóa (BANNED) vẫn không đăng nhập được sau khi đặt lại mật khẩu.
     * Không trả token: sau khi đặt xong, app đưa người dùng về màn đăng nhập.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public void resetPassword(ResetPasswordRequest req, String ip) {
        emailCodes.checkVerifyLimit(ip);
        EmailCode pending = emailCodes.peekResetToken(req.resetToken());
        User user = users.findById(pending.getUserId()).orElseThrow(EmailCodeService::invalidCode);
        if (passwordEncoder.matches(req.newPassword(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Mật khẩu mới phải khác mật khẩu cũ");
        }

        emailCodes.consumeResetToken(req.resetToken());
        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        refreshTokens.revokeAllOfUser(user.getId());
        EventLog.info("auth.password.reset", "userId", user.getId());
    }
}

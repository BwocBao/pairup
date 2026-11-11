package com.pairup.auth.service;

import com.pairup.auth.dto.AuthResponse;
import com.pairup.common.log.EventLog;
import com.pairup.auth.dto.VerifyEmailRequest;
import com.pairup.auth.entity.EmailCode.Purpose;
import com.pairup.common.error.ApiException;
import com.pairup.user.entity.User;
import com.pairup.user.repository.UserRepository;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Xác nhận email sau khi đăng ký: nhập mã 6 số, hoặc xin gửi lại mã. (Việc tạo tài khoản và gửi mã lần đầu nằm
 * ở AuthService.register.)
 */
@Service
public class EmailVerificationService {

    private final UserRepository users;
    private final EmailCodeService emailCodes;
    private final SessionIssuer sessions;

    public EmailVerificationService(UserRepository users, EmailCodeService emailCodes, SessionIssuer sessions) {
        this.users = users;
        this.emailCodes = emailCodes;
        this.sessions = sessions;
    }

    /**
     * NHẬP MÃ XÁC NHẬN EMAIL. Các bước:
     * 0. Giới hạn số lần nhập theo IP (lớp chặn thứ hai, ngoài giới hạn 5 lần sai mỗi mã).
     * 1. Tìm tài khoản theo email. Không có, hoặc ĐÃ xác nhận rồi: báo cùng lỗi INVALID_CODE như nhập sai mã,
     *    để không ai dò được email nào có tài khoản.
     * 2. Kiểm tra mã (EmailCodeService.verify: đúng thì mã bị đánh dấu đã dùng, sai thì tăng số lần sai).
     * 3. Đánh dấu email đã xác nhận.
     * 4. Mở luôn một phiên đăng nhập và trả token, người dùng không phải đăng nhập lại.
     *
     * noRollbackFor: nhập sai ném lỗi nhưng số lần sai (đã tăng ở bước 2) phải được giữ, nếu không giao dịch
     * ngoài này hủy luôn việc đếm và kẻ xấu thử mã không giới hạn.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public AuthResponse verifyEmail(VerifyEmailRequest req, String ip) {
        emailCodes.checkVerifyLimit(ip);
        String email = req.email().trim().toLowerCase(Locale.ROOT);

        User user = users.findByEmail(email)
                .filter(u -> !u.isEmailVerified())
                .orElseThrow(EmailCodeService::invalidCode);

        emailCodes.verify(user, Purpose.VERIFY_EMAIL, req.code());
        user.setEmailVerified(true);
        AuthResponse session = sessions.start(user, req.deviceName());
        EventLog.info("auth.email.verified", "userId", user.getId());
        return session;
    }

    /**
     * GỬI LẠI MÃ XÁC NHẬN. Các bước:
     * 1. Kiểm tra giới hạn gửi (giãn cách 60 giây, 3 mã/giờ/email, 10 mã/giờ/IP) TRƯỚC khi tra cơ sở dữ liệu,
     *    để việc bị chặn hay không không phụ thuộc email có tồn tại.
     * 2. Chỉ khi có tài khoản CHƯA xác nhận mới thật sự cấp mã và gửi email. Còn lại (không có tài khoản, hoặc đã
     *    xác nhận) im lặng không làm gì. Phản hồi luôn như nhau (204), không lộ email nào có tài khoản.
     */
    @Transactional
    public void resend(String rawEmail, String ip) {
        String email = rawEmail.trim().toLowerCase(Locale.ROOT);
        emailCodes.checkSendLimits(email, ip, Purpose.VERIFY_EMAIL);
        users.findByEmail(email)
                .filter(u -> !u.isEmailVerified())
                .ifPresent(u -> emailCodes.issue(u, Purpose.VERIFY_EMAIL));
    }
}

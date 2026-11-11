package com.pairup.auth.service;

import com.pairup.auth.dto.AuthResponse;
import com.pairup.auth.dto.LoginRequest;
import com.pairup.auth.dto.RefreshRequest;
import com.pairup.auth.dto.RegisterRequest;
import com.pairup.auth.dto.RegisterResponse;
import com.pairup.auth.entity.EmailCode.Purpose;
import com.pairup.common.error.ApiException;
import com.pairup.common.log.EventLog;
import com.pairup.common.log.LogMask;
import com.pairup.common.ratelimit.RateLimiter;
import com.pairup.common.security.AuthPrincipal;
import com.pairup.common.security.JwtService;
import com.pairup.progress.service.LevelHistoryService;
import com.pairup.user.dto.UserResponse;
import com.pairup.user.entity.User;
import com.pairup.user.repository.UserRepository;
import com.pairup.user.service.ProfileRules;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Nghiệp vụ tài khoản: đăng ký, đăng nhập, làm mới token, đăng xuất.
 * Việc quản lý refresh token (tạo, xoay vòng, thu hồi) nằm ở RefreshTokenService,
 * việc tạo/đọc access token nằm ở JwtService, việc mở phiên đăng nhập nằm ở SessionIssuer,
 * việc cấp và kiểm tra mã email nằm ở EmailCodeService; lớp này chỉ điều phối.
 * Xác nhận email và quên mật khẩu nằm ở EmailVerificationService và PasswordResetService.
 *
 * GIỚI HẠN TẦN SUẤT (RateLimiter, đếm trong Redis): register, login, refresh đều bị giới hạn theo địa chỉ IP
 * (login còn giới hạn theo email) để chặn kẻ xấu thử mật khẩu hoặc tạo tài khoản hàng loạt. Vượt ngưỡng
 * thì trả 429. Các ngưỡng nằm trong application.yaml (pairup.rate-limit.*).
 */
@Service
public class AuthService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokens;
    private final JwtService jwtService;
    private final RateLimiter rateLimiter;
    private final EmailCodeService emailCodes;
    private final SessionIssuer sessions;
    private final LevelHistoryService levelHistory;
    private final String dummyHash;      // băm giả, để thời gian phản hồi không lộ email nào có thật

    // Các ngưỡng giới hạn tần suất, đọc từ application.yaml (pairup.rate-limit.*)
    @Value("${pairup.rate-limit.register-per-hour}") private int registerPerHour;
    @Value("${pairup.rate-limit.login-per-email-15m}") private int loginPerEmail;
    @Value("${pairup.rate-limit.login-per-ip-15m}") private int loginPerIp;
    @Value("${pairup.rate-limit.refresh-per-minute}") private int refreshPerMinute;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder,
                       JwtService jwtService, RefreshTokenService refreshTokens, RateLimiter rateLimiter,
                       EmailCodeService emailCodes, SessionIssuer sessions, LevelHistoryService levelHistory) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.refreshTokens = refreshTokens;
        this.rateLimiter = rateLimiter;
        this.emailCodes = emailCodes;
        this.sessions = sessions;
        this.levelHistory = levelHistory;
        this.dummyHash = passwordEncoder.encode("dummy-password-not-used");
    }

    /**
     * ĐĂNG KÝ. Tài khoản tạo ra CHƯA xác nhận email, chưa có token; một mã 6 số được gửi tới email. Các bước:
     * 0. Giới hạn tần suất: mỗi IP tối đa N lần đăng ký mỗi giờ (chặn tạo tài khoản hàng loạt), quá thì 429.
     * 1. Chuẩn hóa email (bỏ khoảng trắng, chữ thường) để "A@x.com" và "a@x.com" là một.
     * 2. Email đã thuộc tài khoản ĐÃ xác nhận thì 409 EMAIL_TAKEN. (Việc này làm TRƯỚC khi tính giới hạn gửi mã,
     *    để đăng ký trùng không tốn lượt gửi mã và không bị báo nhầm 429.)
     * 3. Kiểm tra mục tiêu và số phút thuộc danh sách cho phép.
     * 4. Kiểm tra giới hạn gửi mã (cách nhau 60 giây, 3 mã/giờ/email, 10 mã/giờ/IP), quá thì 429.
     * 5. Email đã thuộc tài khoản CHƯA xác nhận: GHI ĐÈ dữ liệu chờ đó bằng dữ liệu mới và tính lại hạn 24 giờ.
     *    Lý do: nếu ai đó đăng ký bằng email của người khác (và không bao giờ xác nhận), người chủ thật đăng ký sau
     *    không bị chặn. Ngược lại là tạo tài khoản mới, băm mật khẩu bằng BCrypt (KHÔNG bao giờ lưu mật khẩu gốc).
     * 6. Cấp mã 6 số; email chỉ được gửi sau khi giao dịch này commit (xem CodeMailListener).
     * 7. Hai người đăng ký cùng email MỚI cùng lúc: cả hai cùng vượt qua bước 2; ràng buộc UNIQUE của CSDL chặn người
     *    thứ hai, ta bắt DataIntegrityViolationException và báo EMAIL_TAKEN.
     * @Transactional: lỗi giữa chừng thì không lưu gì cả.
     */
    @Transactional
    public RegisterResponse register(RegisterRequest req, String ip) {
        rateLimiter.check("rl:register:ip:" + ip, registerPerHour, Duration.ofHours(1));
        String email = req.email().trim().toLowerCase(Locale.ROOT);

        User existing = users.findByEmail(email).orElse(null);
        if (existing != null && existing.isEmailVerified()) {
            throw emailTaken();
        }

        // Quy tắc mục tiêu / số phút dùng chung với "sửa hồ sơ" (ProfileRules) để hai nơi không bao giờ lệch nhau.
        List<String> goals = ProfileRules.validGoals(req.goals());
        int minutes = ProfileRules.validMinutes(req.dailyGoalMinutes());

        emailCodes.checkSendLimits(email, ip, Purpose.VERIFY_EMAIL);

        User user = existing != null ? existing : new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setDisplayName(req.displayName().trim());
        user.setLevel(req.level());
        user.getGoals().clear();
        user.getGoals().addAll(goals);
        user.setDailyGoalMinutes(minutes);
        user.setEmailVerified(false);
        user.setCreatedAt(Instant.now());                // tính lại hạn 24 giờ chờ xác nhận
        user.setLevelChangedAt(user.getCreatedAt());     // mốc trình độ bắt đầu từ lúc đăng ký

        try {
            user = users.saveAndFlush(user); // flush ngay để vi phạm UNIQUE nổ ra ở đây, trong try ngăn chặn race-condition
        } catch (DataIntegrityViolationException e) {
            throw emailTaken();
        }
        levelHistory.recordInitial(user);                // bước đầu của hành trình trình độ (ghi đè nếu đây là đăng ký lại tài khoản chưa xác nhận)
        emailCodes.issue(user, Purpose.VERIFY_EMAIL);
        EventLog.info("auth.register", "userId", user.getId());
        return new RegisterResponse(email, true, emailCodes.codeTtlSeconds(), emailCodes.resendCooldownSeconds());
    }


    /**
     * ĐĂNG NHẬP. Các bước:
     * 0. Giới hạn tần suất theo IP VÀ theo email (mỗi cái tối đa N lần trong 15 phút), quá thì 429. Làm TRƯỚC
     *    khi kiểm tra mật khẩu để kẻ xấu không thể thử mật khẩu vô hạn. Mọi lần gọi đều được đếm, kể cả lần
     *    thành công. Đánh đổi: ai đó cố tình gọi sai nhiều lần với email của bạn có thể khóa bạn 15 phút.
     * 1. Tìm user theo email (đã chuẩn hóa).
     * 2. Kiểm tra mật khẩu bằng BCrypt. Nếu không có user thì vẫn băm với dummyHash để thời gian
     *    phản hồi như nhau, kẻ xấu không đo thời gian để dò email nào có thật.
     * 3. Sai email HOẶC sai mật khẩu đều trả CÙNG một lỗi 401 INVALID_CREDENTIALS (không tiết lộ cái nào sai).
     * 4. Tài khoản BANNED thì 403 ACCOUNT_BANNED (chỉ báo sau khi mật khẩu đúng, tránh lộ trạng thái tài khoản).
     * 5. Email CHƯA xác nhận thì 403 EMAIL_NOT_VERIFIED (cũng chỉ báo sau khi mật khẩu đúng): app đưa người dùng
     *    sang màn nhập mã, và cho bấm "Gửi lại mã" nếu cần.
     * 6. Mở phiên mới (SessionIssuer): tạo một "họ" (familyId) = một thiết bị mới, cấp refresh token đầu tiên của
     *    họ đó và access token JWT (15 phút) mang theo familyId, trả cả hai token cho app.
     * Các bước 0 đến 5 nằm ở {@link #authenticate}, dùng chung với đăng nhập của web admin.
     */
    public AuthResponse login(LoginRequest req, String ip) {
        User user = authenticate(req, ip);
        AuthResponse session = sessions.start(user, req.deviceName());
        EventLog.info("auth.login.success", "userId", user.getId(), "device", req.deviceName());
        return session;
    }

    /**
     * Kiểm tra email và mật khẩu (các bước 0 đến 5 của {@link #login}: giới hạn tần suất, so mật khẩu chống đo thời gian, chặn tài khoản bị khóa
     * và chưa xác nhận email) và trả người dùng, CHƯA mở phiên. Web admin dùng để kiểm tra thêm quyền ADMIN trước khi mở phiên.
     */
    public User authenticate(LoginRequest req, String ip) {
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        rateLimiter.check("rl:login:ip:" + ip, loginPerIp, Duration.ofMinutes(15));
        rateLimiter.check("rl:login:email:" + email, loginPerEmail, Duration.ofMinutes(15));
        User user = users.findByEmail(email).orElse(null);

        // --- CHỐNG TẤN CÔNG ĐO THỜI GIAN (TIMING ATTACK / USER ENUMERATION) ---
        // Hàm băm (BCrypt/Argon2) cố tình chạy rất chậm để chống brute-force (mất ~500ms mỗi lần gọi).
        // Nếu email không tồn tại mà ta báo lỗi văng ra ngay lập tức (chỉ mất 10ms), hacker sẽ
        // dùng đồng hồ đo thời gian phản hồi API để dò ra chính xác email nào có thật trong Database.

        // => Giải pháp: Nếu email không tồn tại (user == null), ta đưa vào một mã băm giả (dummyHash).
        String hash = user != null ? user.getPasswordHash() : dummyHash;

        // Ép CPU LUÔN LUÔN phải chạy hàm matches() nặng nề này trong mọi trường hợp.
        // Kết quả: Dù nhập sai email hay sai mật khẩu, server đều "ngâm" đúng ~500ms mới trả kết quả.
        // Hacker bị mù hoàn toàn, không thể dùng thời gian để dò tìm email khách hàng được nữa.
        boolean passwordOk = passwordEncoder.matches(req.password(), hash);

        if (user == null || !passwordOk) {
            // Chỉ ghi vào LOG nội bộ lý do thật (không có tài khoản hay sai mật khẩu) và email đã che bớt, để điều tra dò mật khẩu;
            // người gọi vẫn nhận cùng một thông báo cho cả hai trường hợp, không cho kẻ xấu dò email.
            EventLog.warn("auth.login.failed", "reason", user == null ? "unknown_email" : "wrong_password", "email", LogMask.email(email));
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                    "Email hoặc mật khẩu không đúng");
        }
        if ("BANNED".equals(user.getStatus())) {
            EventLog.warn("auth.login.blocked", "reason", "ACCOUNT_BANNED", "userId", user.getId());
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_BANNED", "Tài khoản đã bị khóa");
        }

        if (!user.isEmailVerified()) {
            EventLog.info("auth.login.blocked", "reason", "EMAIL_NOT_VERIFIED", "userId", user.getId());
            throw new ApiException(HttpStatus.FORBIDDEN, "EMAIL_NOT_VERIFIED",
                    "Email chưa được xác nhận, vui lòng nhập mã đã gửi tới email của bạn");
        }

        return user;
    }

    /**
     * LÀM MỚI TOKEN. Mọi logic kiểm tra và xoay vòng nằm ở RefreshTokenService.rotate
     * (xem chú thích ở đó). Ở đây chỉ nhận kết quả (user, refresh token mới, họ) và tạo access token mới
     * cùng họ, để token mới vẫn thuộc đúng thiết bị cũ.
     * Có giới hạn tần suất theo IP (mặc định 60 lần mỗi phút) để chặn kẻ đoán refresh token.
     */
    public AuthResponse refresh(RefreshRequest req, String ip) {
        rateLimiter.check("rl:refresh:ip:" + ip, refreshPerMinute, Duration.ofMinutes(1));
        RefreshTokenService.Rotation r = refreshTokens.rotate(req.refreshToken());
        return new AuthResponse(jwtService.generateAccessToken(r.user(), r.familyId()),
                jwtService.accessTtlSeconds(), r.refreshToken(), UserResponse.from(r.user()));
    }

    /**
     * ĐĂNG XUẤT THIẾT BỊ ĐANG DÙNG: thu hồi toàn bộ refresh token của "họ" lấy từ access token (trong
     * CSDL) và ghi họ vào danh sách đen Redis, nên access token đang cầm cũng bị từ chối NGAY ở yêu cầu sau
     * (không phải chờ hết 15 phút). Việc ghi Redis nằm trong RefreshTokenService.revokeFamily.
     */
    public void logout(AuthPrincipal principal) {
        refreshTokens.revokeFamily(principal.familyId());
        EventLog.info("auth.logout", "userId", principal.userId());
    }

    /**
     * ĐĂNG XUẤT MỌI THIẾT BỊ: thu hồi mọi refresh token của người dùng này (CSDL) và ghi mốc "mọi access
     * token cấp trước thời điểm này đều vô hiệu" vào Redis. Đăng nhập lại sau đó vẫn dùng bình thường.
     */
    public void logoutAll(Long userId) {
        refreshTokens.revokeAllOfUser(userId);
        EventLog.info("auth.logout.all", "userId", userId);
    }

    /**
     * ĐĂNG XUẤT MỌI THIẾT BỊ KHÁC, GIỮ MÁY ĐANG CẦM: thu hồi từng thiết bị còn lại của người dùng (xem
     * RefreshTokenService.revokeOthersOfUser). Thiết bị gọi API giữ nguyên token, không phải đăng nhập lại.
     */
    public void logoutOthers(AuthPrincipal principal) {
        int revoked = refreshTokens.revokeOthersOfUser(principal.userId(), principal.familyId());
        EventLog.info("auth.logout.others", "userId", principal.userId(), "devices", revoked);
    }

    private ApiException emailTaken() {
        return new ApiException(HttpStatus.CONFLICT, "EMAIL_TAKEN", "Email đã được đăng ký");
    }
}
package com.pairup.auth.service;

import com.pairup.auth.entity.EmailCode;
import com.pairup.auth.entity.EmailCode.Purpose;
import com.pairup.auth.repository.EmailCodeRepository;
import com.pairup.common.error.ApiException;
import com.pairup.common.ratelimit.RateLimiter;
import com.pairup.user.entity.User;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cơ chế mã 6 số gửi qua email, dùng chung cho xác nhận email và quên mật khẩu. Các nguyên tắc:
 *
 * - Mã sinh bằng SecureRandom (không đoán được), chỉ ở trong bộ nhớ cho tới khi gửi email. CSDL chỉ lưu HMAC.
 * - Sống 10 phút, dùng một lần, tối đa 5 lần nhập sai, chỉ mã MỚI NHẤT hợp lệ.
 * - Chống spam: giãn cách 60 giây giữa hai lần gửi, tối đa 3 mã/giờ/email và 10 mã/giờ/IP.
 * - Mọi lỗi nhập mã trả CÙNG một thông báo INVALID_CODE (không cho biết mã sai, hết hạn hay đã dùng).
 */
@Service
public class EmailCodeService {

    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private final EmailCodeRepository codes;
    private final RateLimiter rateLimiter;
    private final ApplicationEventPublisher events;
    private final SecretKeySpec hmacKey;
    private final Duration ttl;
    private final Duration resendCooldown;
    private final Duration resetTokenTtl;
    private final int maxAttempts;
    private final SecureRandom random = new SecureRandom();

    // Ngưỡng giới hạn tần suất, đọc từ application.yaml (pairup.rate-limit.*)
    @Value("${pairup.rate-limit.code-send-per-email-per-hour}") private int sendPerEmailPerHour;
    @Value("${pairup.rate-limit.code-send-per-ip-per-hour}") private int sendPerIpPerHour;
    @Value("${pairup.rate-limit.code-verify-per-ip-15m}") private int verifyPerIp15m;

    public EmailCodeService(EmailCodeRepository codes, RateLimiter rateLimiter, ApplicationEventPublisher events,
                            @Value("${pairup.email-code.secret}") String secret,
                            @Value("${pairup.email-code.ttl}") Duration ttl,
                            @Value("${pairup.email-code.resend-cooldown}") Duration resendCooldown,
                            @Value("${pairup.email-code.reset-token-ttl}") Duration resetTokenTtl,
                            @Value("${pairup.email-code.max-attempts}") int maxAttempts) {
        // Khóa bí mật phải đủ dài, chặn ngay lúc khởi động để không thể vô tình chạy với khóa yếu
        byte[] key = secret.getBytes(StandardCharsets.UTF_8);
        if (key.length < 32) {
            throw new IllegalStateException("pairup.email-code.secret phải dài ít nhất 32 ký tự");
        }
        this.codes = codes;
        this.rateLimiter = rateLimiter;
        this.events = events;
        this.hmacKey = new SecretKeySpec(key, HMAC_ALGORITHM);
        this.ttl = ttl;
        this.resendCooldown = resendCooldown;
        this.resetTokenTtl = resetTokenTtl;
        this.maxAttempts = maxAttempts;
    }

    public long codeTtlSeconds() {
        return ttl.toSeconds();
    }

    public long resendCooldownSeconds() {
        return resendCooldown.toSeconds();
    }

    public long resetTokenTtlSeconds() {
        return resetTokenTtl.toSeconds();
    }

    /**
     * Kiểm tra giới hạn GỬI mã TRƯỚC khi làm bất cứ việc gì khác. Khóa đếm dùng CHÍNH CHUỖI email người dùng gõ,
     * không phụ thuộc email có tài khoản hay không, nên kẻ xấu không phân biệt được hai trường hợp qua việc bị
     * chặn hay không (chống dò email).
     * 1. Giãn cách: cùng một email chỉ được gửi lại sau 60 giây.
     * 2. Tối đa 3 mã mỗi giờ cho một email (không để ai dùng PairUp spam hộp thư của người khác).
     * 3. Tối đa 10 mã mỗi giờ cho một IP.
     * Vượt thì ném 429.
     */
    public void checkSendLimits(String email, String ip, Purpose purpose) {
        rateLimiter.check("rl:code-cooldown:" + purpose + ":" + email, 1, resendCooldown);
        rateLimiter.check("rl:code-send:email:" + email, sendPerEmailPerHour, Duration.ofHours(1));
        rateLimiter.check("rl:code-send:ip:" + ip, sendPerIpPerHour, Duration.ofHours(1));
    }

    /**
     * Giới hạn số lần NHẬP mã / dùng resetToken theo IP (30 lần/15 phút). Là lớp chặn thứ hai: lớp thứ nhất là
     * 5 lần sai mỗi mã. Không có lớp này, kẻ xấu có thể xin mã cho rất nhiều email và thử từng cái.
     */
    public void checkVerifyLimit(String ip) {
        rateLimiter.check("rl:code-verify:ip:" + ip, verifyPerIp15m, Duration.ofMinutes(15));
    }

    /**
     * CẤP MÃ MỚI cho một người. Các bước:
     * 1. Hủy mọi mã đang mở cùng mục đích, để chỉ mã mới nhất dùng được.
     * 2. Sinh mã 6 số ngẫu nhiên an toàn (000000 đến 999999).
     * 3. Lưu HMAC của mã (không lưu mã gốc) cùng hạn dùng.
     * 4. Phát sự kiện CodeIssuedEvent; email chỉ được gửi SAU KHI giao dịch này commit (xem CodeMailListener).
     * Phải gọi trong một giao dịch (@Transactional ở nơi gọi).
     */
    @Transactional
    public void issue(User user, Purpose purpose) {
        Instant now = Instant.now();
        codes.invalidateOpen(user.getId(), purpose, now);

        String code = String.format("%06d", random.nextInt(1_000_000));
        EmailCode ec = new EmailCode();
        ec.setUserId(user.getId());
        ec.setPurpose(purpose);
        ec.setCodeHash(codeHash(user.getId(), purpose, code));
        ec.setCreatedAt(now);
        ec.setExpiresAt(now.plus(ttl));
        codes.save(ec);

        events.publishEvent(new CodeIssuedEvent(user.getEmail(), code, purpose, ttl));
    }

    /**
     * KIỂM TRA MÃ người dùng nhập. Các bước:
     * 1. Lấy mã mới nhất còn dùng được của người này (và KHÓA dòng để đếm lần sai không bị mất khi hai yêu cầu
     *    đến cùng lúc). Không có (chưa xin, hết hạn, đã dùng) thì INVALID_CODE.
     * 2. So HMAC của mã nhập vào với HMAC đã lưu bằng phép so sánh thời gian cố định (isEqual), để kẻ xấu không
     *    đo thời gian phản hồi mà đoán từng chữ số.
     * 3. Sai: tăng số lần sai; chạm ngưỡng thì HỦY mã (phải xin mã mới). Rồi vẫn báo INVALID_CODE.
     * 4. Đúng: đánh dấu đã dùng (dùng một lần) và trả về dòng mã.
     *
     * noRollbackFor: khi nhập sai ta ném lỗi NHƯNG vẫn phải lưu số lần sai. Mặc định ném RuntimeException làm hủy
     * giao dịch, mất luôn việc đếm và kẻ xấu thử mãi không giới hạn. Nơi GỌI hàm này cũng phải dùng noRollbackFor
     * (giao dịch ngoài mà bị đánh dấu hủy thì việc đếm này cũng mất theo).
     */
    @Transactional(noRollbackFor = ApiException.class)
    public EmailCode verify(User user, Purpose purpose, String code) {
        Instant now = Instant.now();
        EmailCode ec = codes
                .findFirstByUserIdAndPurposeAndUsedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
                        user.getId(), purpose, now)
                .orElseThrow(EmailCodeService::invalidCode);

        boolean ok = MessageDigest.isEqual(
                codeHash(user.getId(), purpose, code).getBytes(StandardCharsets.UTF_8),
                ec.getCodeHash().getBytes(StandardCharsets.UTF_8));
        if (!ok) {
            ec.setAttempts(ec.getAttempts() + 1);
            if (ec.getAttempts() >= maxAttempts) {
                ec.setUsedAt(now);                 // quá số lần sai: hủy mã
            }
            throw invalidCode();
        }
        ec.setUsedAt(now);
        return ec;
    }

    /**
     * Cấp "resetToken" cho dòng mã vừa được nhập ĐÚNG (chỉ quên mật khẩu). resetToken là chuỗi ngẫu nhiên 256 bit
     * trả cho app để dùng ở bước đặt mật khẩu mới; CSDL chỉ lưu SHA-256 của nó (256 bit ngẫu nhiên nên SHA-256
     * thường là đủ, khác với mã 6 số). Sống 10 phút.
     */
    @Transactional
    public String attachResetToken(EmailCode ec) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        ec.setResetTokenHash(sha256(token));
        ec.setResetTokenExpiresAt(Instant.now().plus(resetTokenTtl));
        return token;
    }

    /**
     * KIỂM TRA VÉ NHƯNG KHÔNG XÉ VÉ (Peek)
     *
     * Dùng để kiểm tra xem resetToken (vé đổi mật khẩu) còn hợp lệ hay không.
     * Tại sao không xé luôn? Để lỡ user gõ mật khẩu mới bị lỗi (chưa đủ độ khó, trùng pass cũ...),
     * thì vé vẫn còn nguyên. User chỉ việc sửa lại mật khẩu gõ lần 2 mà không phải đi xin vé mới.
     * Chỉ khi nào mọi thủ tục đổi pass thành công mỹ mãn thì mới gọi hàm consumeResetToken() để xé vé.
     */
    // Điểm nhấn: Nếu ném ra lỗi ApiException (do vé hết hạn/sai), thì KHÔNG được Rollback lại.
    // Việc sửa đổi (xóa vé hết hạn ở bên dưới) VẪN PHẢI được lưu xuống Database.
    @Transactional(noRollbackFor = ApiException.class)
    public EmailCode peekResetToken(String token) {

        // 1. Mang chuỗi token (plain text) đi băm SHA-256 rồi tìm trong Database.
        // Nếu không thấy -> Vé giả -> Ném lỗi INVALID_CODE đuổi về luôn.
        EmailCode ec = codes.findByResetTokenHash(sha256(token))
                .orElseThrow(EmailCodeService::invalidCode);

        // 2. Tìm thấy vé thật, nhưng phải xem CÒN HẠN SỬ DỤNG không?
        if (ec.getResetTokenExpiresAt() == null || ec.getResetTokenExpiresAt().isBefore(Instant.now())) {
            // Trường hợp vé đã hết hạn:
            // Chủ động dọn rác bằng cách xóa băm (set thành null) trong DB.
            ec.setResetTokenHash(null);

            // Ném lỗi đuổi về. (Nhờ cái @Transactional(noRollbackFor...) ở trên,
            // thao tác xóa rác này vẫn được Commit vào DB dù có ném lỗi).
            throw invalidCode();
        }

        // 3. Vượt qua mọi trạm kiểm soát -> Vé thật & Còn hạn.
        // Trả về Entity cho code bên ngoài dùng (nhưng trong DB vé vẫn còn nguyên, chưa bị xóa).
        return ec;
    }

    /**
     * Dùng resetToken để đặt mật khẩu mới. Tìm dòng theo băm của token (và KHÓA dòng), kiểm tra còn hạn, rồi XÓA
     * băm đi để token chỉ dùng được MỘT lần (gửi lại lần hai sẽ không tìm thấy). Token sai, hết hạn hoặc đã dùng
     * đều báo INVALID_CODE. Trả về dòng mã để lấy được người dùng.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public EmailCode consumeResetToken(String token) {
        EmailCode ec = codes.findByResetTokenHash(sha256(token)).orElseThrow(EmailCodeService::invalidCode);
        if (ec.getResetTokenExpiresAt() == null || ec.getResetTokenExpiresAt().isBefore(Instant.now())) {
            ec.setResetTokenHash(null);            // hết hạn thì xóa luôn
            throw invalidCode();
        }
        ec.setResetTokenHash(null);                // dùng một lần
        return ec;
    }

    /**
     - HMAC-SHA256(khóa bí mật, "userId:mục đích:mã") rồi đổi sang 64 ký tự hex. Gắn cả userId và mục đích vào nội
     - dung để cùng một mã 6 số ở hai người, hoặc ở hai mục đích khác nhau, cho ra hai bản băm khác nhau.
     */
    private String codeHash(Long userId, Purpose purpose, String code) {
        try {
            // 1. Khởi tạo "máy xay" với thuật toán mã hóa được cấu hình (ví dụ: HmacSHA256)
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);

            // 2. Cài "chìa khóa bí mật" (Secret Key) của Server.
            // Không có chìa khóa này, hacker không thể tự tạo ra bản băm giả mạo hoặc dịch ngược.
            mac.init(hmacKey);

            // 3. Trộn "gia vị" (userId và purpose) chung với mã OTP 6 số để tránh đụng hàng.
            // Dù 2 người cùng nhận mã 123456, kết quả băm ra vẫn khác nhau 100%.
            // Lệnh doFinal() thực hiện băm và trả về kết quả là mảng byte (nhị phân).
            byte[] out = mac.doFinal((userId + ":" + purpose + ":" + code).getBytes(StandardCharsets.UTF_8));

            // 4. Dịch mảng nhị phân khó đọc đó thành chuỗi chữ/số chuẩn (Hexadecimal dài 64 ký tự).
            // Nhờ vậy ta có thể lưu nó dễ dàng vào cột VARCHAR trong Database.
            return HexFormat.of().formatHex(out);

        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Băm SHA-256 (không khóa) rồi đổi sang 64 ký tự hex, chỉ dùng cho resetToken. Khác {@link #codeHash} (HMAC có khóa bí mật) ở chỗ: mã 6 số chỉ có
     * một triệu khả năng nên phải có khóa bí mật thì kẻ trộm CSDL mới không dò ngược được; còn resetToken là 256 bit ngẫu nhiên, không thể dò, nên SHA-256 là đủ.
     */
    private static String sha256(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Một thông báo chung cho mọi lỗi nhập mã, không tiết lộ lý do cụ thể. */
    static ApiException invalidCode() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CODE", "Mã không đúng hoặc đã hết hạn");
    }
}

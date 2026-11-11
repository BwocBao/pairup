package com.pairup.auth.service;

import com.pairup.auth.entity.RefreshToken;
import com.pairup.auth.repository.RefreshTokenRepository;
import com.pairup.common.error.ApiException;
import com.pairup.common.log.EventLog;
import com.pairup.common.security.TokenRevocationService;
import com.pairup.common.web.ClientInfo;
import com.pairup.user.entity.User;
import com.pairup.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Quản lý refresh token. Ý tưởng chính:
 * - Refresh token là chuỗi ngẫu nhiên 256 bit. CSDL chỉ lưu BẢN BĂM SHA-256, không lưu chuỗi gốc,
 *   nên lộ CSDL cũng không có token dùng được.
 * - Mỗi lần đăng nhập tạo một "họ" (familyId) = một thiết bị. Các token xoay vòng trong cùng họ.
 * - Mỗi lần dùng, token cũ bị đánh dấu "đã dùng" (used_at) và nối tới token mới (replaced_by).
 * - Token cũ bị đưa lại sau thời gian ân hạn nghĩa là có kẻ giữ bản sao: thu hồi CẢ HỌ.
 *
 * Vòng đời một token: [còn dùng] --refresh--> [đã dùng] ; [còn dùng/đã dùng] --thu hồi--> [đã thu hồi]
 */
@Service
public class RefreshTokenService {

    /**
     * Thùng chứa dữ liệu trả về cho một lần xoay vòng.
     *
     * TẠI SAO LẠI DÙNG RECORD VÀ ĐẶT CHUI VÀO TRONG CLASS NÀY (Nested Record)?
     * 1. Code siêu ngắn: Dùng `record` (Java 16) thay cho Class thông thường để không phải tự viết Constructor và Getters dài dòng.
     * 2. Gom cụm (High Cohesion): Object này chỉ phục vụ duy nhất hàm rotate() bên dưới. Đặt ở đây để lúc đọc code dễ tra cứu, không làm rác thư mục dự án.
     * 3. CHỐNG RÒ RỈ BỘ NHỚ (Memory Leak): Trong Java, một class lồng bình thường sẽ chứa con trỏ ẩn (this$0) trỏ ngược ra class cha.
     *    Nhưng `record` được trình biên dịch Java mặc định ép thành `static`.
     *    Nhờ "cái kéo" static này, Rotation trở thành một thực thể độc lập 100%. Nó có thể chở dữ liệu đi khắp hệ thống
     *    mà không kéo theo bộ nhớ (con trỏ) của ông nội RefreshTokenService đi cùng.
     */
    public record Rotation(User user, String refreshToken, UUID familyId) {
    }

    private final RefreshTokenRepository tokens;
    private final UserRepository users;
    private final TokenRevocationService revocation;   // danh sách đen access token trong Redis
    private final Duration ttl;
    private final Duration grace;
    private final SecureRandom random = new SecureRandom();

    public RefreshTokenService(RefreshTokenRepository tokens, UserRepository users,
                               TokenRevocationService revocation,
                               @Value("${pairup.jwt.refresh-token-ttl}") Duration ttl,
                               @Value("${pairup.jwt.refresh-grace}") Duration grace) {
        this.tokens = tokens;
        this.users = users;
        this.revocation = revocation;
        this.ttl = ttl;
        this.grace = grace;
    }

    /**
     * Tạo refresh token ĐẦU TIÊN của một họ (gọi lúc đăng nhập).
     * Sinh chuỗi ngẫu nhiên, lưu bản băm + hạn dùng vào CSDL, trả về chuỗi GỐC để gửi cho app.
     * Đây là lần DUY NHẤT chuỗi gốc tồn tại ở server: lát nữa server không còn khôi phục lại được.
     */
    @Transactional
    public String issue(Long userId, UUID familyId, String deviceName) {
        return issue(userId, familyId, deviceName, ClientInfo.NONE);
    }

    /** Như trên, kèm User-Agent và IP của yêu cầu đăng nhập (chỉ admin xem, giúp điều tra khi tài khoản bị lạm dụng). */
    @Transactional
    public String issue(Long userId, UUID familyId, String deviceName, ClientInfo client) {
        String raw = newRawToken();
        RefreshToken token = build(userId, familyId, raw, deviceName, Instant.now());
        token.setDeviceInfo(client.userAgent());
        token.setIp(client.ip());
        tokens.save(token);
        return raw;
    }

    /**
     * Thu hồi cả họ (thiết bị) của một refresh token cho trước theo CHUỖI GỐC (đăng xuất khi chỉ có token, không có access token còn hạn:
     * web admin đăng xuất bằng cookie). Chuỗi không tồn tại thì bỏ qua, không lỗi (đăng xuất lặp lại vô hại).
     */
    @Transactional
    public void revokeByRawToken(String rawToken) {
        tokens.findByTokenHash(hash(rawToken)).ifPresent(t -> revokeFamily(t.getFamilyId()));
    }

    /**
     * XOAY VÒNG refresh token (lõi của POST /api/auth/refresh). Các bước:
     * 1. Băm chuỗi nhận được, tìm dòng tương ứng và KHÓA dòng đó (SELECT ... FOR UPDATE), để hai yêu cầu
     *    cùng token đến cùng lúc được xử lý lần lượt chứ không song song.
     * 2. Không tìm thấy, hoặc đã bị thu hồi, hoặc hết hạn -> 401 INVALID_REFRESH.
     * 3. Token đã được dùng rồi (used_at khác rỗng):
     *    - dùng lại trong thời gian ân hạn (vài giây): chấp nhận, vì app có thể gửi trùng do mạng chậm;
     *    - dùng lại sau thời gian ân hạn: có người giữ bản sao -> thu hồi CẢ HỌ, 401 REFRESH_REUSED.
     * 4. Người dùng bị BANNED -> thu hồi cả họ, 403 ACCOUNT_BANNED.
     * 5. Cấp token mới cùng họ, đánh dấu token cũ đã dùng và trỏ replaced_by tới token mới.
     *
     * TẠI SAO BẮT BUỘC PHẢI CÓ: noRollbackFor = ApiException.class? (Chống lỗ hổng Rollback)
     * - Mặc định của Spring: Hễ cứ ném ra lỗi (throw Exception) là nó sẽ tự động Rollback (Hủy bỏ) mọi thay đổi Database trong hàm.
     * - Vấn đề thực tế: Ở Bước 3 bên dưới, khi phát hiện Token cũ bị xài lại (có dấu hiệu hacker mạo danh), hệ thống
     *   sẽ làm 2 việc: (1) Cập nhật DB để khóa toàn bộ thiết bị (revokeFamily) và (2) Ném lỗi ApiException báo 401.
     * - Hậu quả nếu không có cờ này: Lỗi văng ra -> Spring kích hoạt Rollback -> Lệnh khóa thiết bị ở (1) bị hủy bỏ.
     *   Database vẫn y nguyên, hacker vẫn sống nhăn răng và tiếp tục gửi request phá hoại!
     *
     * => Dùng `noRollbackFor` để dặn Spring: "Nếu thấy lỗi ApiException thì cứ ném ra ngoài để chặn request,
     *    NHƯNG bắt buộc phải COMMIT (Lưu) những án phạt (revoke) tao đã ghi xuống Database!".
     */
    @Transactional(noRollbackFor = ApiException.class)
    public Rotation rotate(String rawToken) {
        // Bước 1: băm chuỗi nhận được rồi tìm theo bản băm (CSDL không có chuỗi gốc). Dòng này cũng bị KHÓA.
        // Không tìm thấy nghĩa là token bịa hoặc đã bị xóa -> 401.
        RefreshToken old = tokens.findByTokenHash(hash(rawToken)).orElseThrow(this::invalid);
        Instant now = Instant.now();

        // Bước 2: token đã bị thu hồi (đăng xuất...) hoặc quá hạn 30 ngày thì vô dụng.
        if (old.getRevokedAt() != null || old.getExpiresAt().isBefore(now)) {
            throw invalid();
        }

        // Bước 3: token đã được dùng rồi (đã có người đổi lấy token mới)?
        // Nếu mới dùng cách đây ít (trong thời gian ân hạn) thì bỏ qua điều kiện này và đi tiếp: đó thường là app gửi
        // trùng do mạng chậm. Nếu đã dùng từ lâu mà còn bị đưa lại, nghĩa là có HAI bên cùng giữ token này
        // (người thật và kẻ trộm), ta không biết ai là ai nên thu hồi tất cả.
        if (old.getUsedAt() != null
                && Duration.between(old.getUsedAt(), now).compareTo(grace) > 0) {
            // Token đã dùng từ lâu mà vẫn bị đưa lại: có người đang dùng token cũ -> thu hồi cả họ
            tokens.revokeFamily(old.getFamilyId(), now);
            revocation.revokeFamily(old.getFamilyId());     // access token của thiết bị này cũng bị chặn NGAY
            EventLog.warn("auth.refresh.reuse_detected", "userId", old.getUserId(), "familyId", old.getFamilyId());
            throw new ApiException(HttpStatus.UNAUTHORIZED, "REFRESH_REUSED",
                    "Phiên đăng nhập đã bị thu hồi, vui lòng đăng nhập lại");
        }

        // Bước 4: tài khoản bị khóa thì không được làm mới nữa. Thu hồi cả họ để mọi token còn lại cũng vô dụng.
        User user = users.findById(old.getUserId()).orElseThrow(this::invalid);
        if ("BANNED".equals(user.getStatus())) {
            tokens.revokeFamily(old.getFamilyId(), now);
            revocation.revokeFamily(old.getFamilyId());
            EventLog.warn("auth.refresh.blocked", "reason", "ACCOUNT_BANNED", "userId", user.getId());
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_BANNED", "Tài khoản đã bị khóa");
        }

        // Bước 5: cấp token MỚI cùng họ (cùng thiết bị) rồi đánh dấu token cũ "đã dùng" và nối nó tới token mới.
        // Chỉ ghi used_at LẦN ĐẦU (nếu đang ở vùng ân hạn thì giữ mốc cũ, để thời gian ân hạn không bị kéo dài mãi).
        // Không cần gọi save cho "old": nó đang được Hibernate theo dõi trong giao dịch, sửa xong là tự ghi xuống
        // CSDL khi giao dịch kết thúc.
        String newRaw = newRawToken();
        RefreshToken replacement = build(user.getId(), old.getFamilyId(), newRaw, old.getDeviceName(), now);
        replacement.setDeviceInfo(old.getDeviceInfo());              // cùng thiết bị: giữ thông tin lúc đăng nhập
        replacement.setIp(old.getIp());
        RefreshToken next = tokens.save(replacement);
        if (old.getUsedAt() == null) {
            old.setUsedAt(now);
        }
        old.setReplacedBy(next.getId());
        return new Rotation(user, newRaw, old.getFamilyId());
    }

    /**
     * Thu hồi một thiết bị (đăng xuất một thiết bị). Làm HAI việc:
     * 1. CSDL: đánh dấu mọi refresh token của họ là đã thu hồi (không làm mới được nữa).
     * 2. Redis: ghi họ vào danh sách đen để access token đang cầm (còn tới 15 phút) cũng bị chặn ngay.
     */
    @Transactional
    public void revokeFamily(UUID familyId) {
        tokens.revokeFamily(familyId, Instant.now());
        revocation.revokeFamily(familyId);
    }

    /**
     * Thu hồi mọi thiết bị của một người (đăng xuất mọi thiết bị, sau này cả đổi mật khẩu, khóa tài khoản).
     * CSDL: thu hồi mọi refresh token. Redis: ghi mốc "mọi token cấp trước giờ này đều vô hiệu".
     */
    @Transactional
    public void revokeAllOfUser(Long userId) {
        tokens.revokeAllOfUser(userId, Instant.now());
        revocation.revokeUserTokensIssuedBefore(userId);
    }

    /**
     * Thu hồi mọi thiết bị của một người TRỪ thiết bị {@code keepFamilyId} (đăng xuất mọi thiết bị khác, giữ máy đang cầm).
     * Mỗi thiết bị khác được thu hồi đúng như đăng xuất một thiết bị (CSDL và danh sách đen Redis, nên access token còn hạn của nó
     * cũng chết ngay và WebSocket của nó bị đóng). Thiết bị giữ lại không bị đụng tới. Trả số thiết bị đã đăng xuất.
     *
     * Không dùng mốc "mọi token cấp trước giờ này vô hiệu" của {@link #revokeAllOfUser} vì mốc đó cũng giết luôn access token của thiết bị giữ lại.
     */
    @Transactional
    public int revokeOthersOfUser(Long userId, UUID keepFamilyId) {
        List<UUID> others = tokens.findActiveFamiliesExcept(userId, keepFamilyId);
        for (UUID family : others) {
            revokeFamily(family);
        }
        return others.size();
    }

    /** Dựng dòng refresh token để lưu: CHỈ lưu bản băm ({@link #hash}), chuỗi gốc {@code raw} chỉ trả cho app một lần rồi bỏ. Hết hạn sau {@code ttl} kể từ {@code now}. */
    private RefreshToken build(Long userId, UUID familyId, String raw, String deviceName, Instant now) {
        RefreshToken t = new RefreshToken();
        t.setUserId(userId);
        t.setFamilyId(familyId);
        t.setTokenHash(hash(raw));
        t.setDeviceName(deviceName);
        t.setCreatedAt(now);
        t.setExpiresAt(now.plus(ttl));
        return t;
    }

    /**
     * Sinh chuỗi refresh token: 32 byte ngẫu nhiên an toàn mật mã (SecureRandom, không dùng Random vì Random
     * đoán được), mã hóa Base64 an toàn cho URL, ra chuỗi 43 ký tự.
     */
    private String newRawToken() {
        byte[] bytes = new byte[32];                       // 256 bit ngẫu nhiên
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * Băm SHA-256 rồi đổi sang 64 ký tự hex.
     * - Tại sao không dùng BCrypt (chạy chậm) như mật khẩu?
     *   Mật khẩu do người dùng đặt rất dễ đoán (như 123456), nên cần BCrypt làm chậm tốc độ dò tìm của hacker.
     *   Ngược lại, Refresh Token là chuỗi ngẫu nhiên 256-bit do máy sinh ra, số lượng tổ hợp là vô tận,
     *   hacker không thể dò (brute-force) được. Do đó, băm chậm là thừa thãi và gây tốn CPU.
     * - Tại sao vẫn phải băm bằng SHA-256 (chạy nhanh)?
     *   Để mã hóa một chiều. Nếu hacker trộm được Database, chúng chỉ thấy bản băm,
     *   không thể dịch ngược ra token thật để mạo danh người dùng gọi API.
     */
    static String hash(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private ApiException invalid() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH",
                "Phiên đăng nhập không hợp lệ hoặc đã hết hạn");
    }
}
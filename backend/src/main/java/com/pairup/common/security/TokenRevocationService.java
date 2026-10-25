package com.pairup.common.security;

import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * "Danh sách đen" access token, lưu trong Redis.
 *
 * VÌ SAO CẦN: access token là JWT, server kiểm tra bằng chữ ký chứ không hỏi CSDL, nên mặc định không có
 * cách nào vô hiệu một token trước khi nó hết hạn (15 phút). Muốn "đăng xuất có hiệu lực ngay", ta ghi
 * vào Redis (rất nhanh) rằng token nào đã bị thu hồi, và JwtAuthFilter tra danh sách này ở mỗi yêu cầu.
 *
 * HAI LOẠI GHI NHẬN:
 * - auth:deny:fid:{familyId}        : mọi access token của MỘT THIẾT BỊ (cùng họ) bị từ chối.
 *                                      Dùng khi đăng xuất một thiết bị, hoặc phát hiện dùng lại refresh token cũ.
 * - auth:revoked-before:{userId}    : mọi access token của người này CẤP TRƯỚC thời điểm ghi đều bị từ chối.
 *                                      Dùng khi đăng xuất mọi thiết bị (sau này cả đổi mật khẩu, khóa tài khoản).
 *                                      Không cần biết người đó đang giữ những token nào, chỉ cần một mốc thời gian.
 *                                      Đăng nhập lại sau đó cấp token mới (mốc "ts" lớn hơn) nên vẫn dùng được.
 *
 * MỖI KHÓA CÓ HẠN SỐNG = hạn access token + 1 phút: sau thời gian đó mọi token bị thu hồi đã tự hết hạn,
 * không cần giữ khóa nữa, Redis không bị đầy.
 */
@Service
public class TokenRevocationService {

    private static final String FAMILY = "auth:deny:fid:";
    private static final String USER_BEFORE = "auth:revoked-before:";

    private final StringRedisTemplate redis;
    private final ApplicationEventPublisher events;
    private final Duration keepFor;

    public TokenRevocationService(StringRedisTemplate redis, ApplicationEventPublisher events,
                                  @Value("${pairup.jwt.access-token-ttl}") Duration accessTtl) {
        this.redis = redis;
        this.events = events;
        this.keepFor = accessTtl.plusMinutes(1);
    }

    /**
     * Từ chối mọi access token của một thiết bị (một họ refresh token). Lệnh Redis: SET key 1 EX giây.
     * Rồi phát FamilyRevokedEvent để các kết nối WebSocket đang mở của thiết bị đó bị đóng ngay (xem WebSocketSessionRegistry).
     */
    public void revokeFamily(UUID familyId) {
        redis.opsForValue().set(FAMILY + familyId, "1", keepFor);
        events.publishEvent(new FamilyRevokedEvent(familyId));
    }

    /**
     * Từ chối mọi access token của người này đã cấp TRƯỚC thời điểm hiện tại (tính bằng mili giây), rồi phát
     * UserTokensRevokedEvent kèm đúng mốc đó để đóng các kết nối WebSocket cũ của người này.
     */
    public void revokeUserTokensIssuedBefore(Long userId) {
        long now = System.currentTimeMillis();
        redis.opsForValue().set(USER_BEFORE + userId, String.valueOf(now), keepFor);
        events.publishEvent(new UserTokensRevokedEvent(userId, now));
    }

    /**
     * Kiểm tra xem Token này đã bị thu hồi chưa? JwtAuthFilter gọi hàm này sau khi token đã qua kiểm tra chữ ký.
     *
     * Cơ chế thu hồi 2 cấp độ (2-Tier Revocation):
     * 1. Cấp độ thiết bị (FAMILY): Bắn tỉa từng thiết bị.
     *    - Dùng khi người dùng chủ động "Đăng xuất khỏi thiết bị A". (Chỉ tốn 1 lệnh EXISTS).
     *
     * 2. Cấp độ toàn cục (USER_BEFORE): Quét diện rộng (Kill-switch).
     *    - Dùng khi: Đổi mật khẩu, Khóa tài khoản (Ban), Đăng xuất tất cả thiết bị.
     *    - TẠI SAO KHÔNG REVOKE TOÀN BỘ FAMILY_ID?
     *      Vì làm vậy phải query DB để lấy danh sách thiết bị (chậm), lưu nhiều key rác vào Redis tốn RAM (O(N)),
     *      và dễ lọt lưới nếu có thiết bị mới vừa đăng nhập cùng lúc (Race condition).
     *      Thay vào đó, ta chỉ cần lưu 1 mốc thời gian duy nhất (O(1)). Bất kỳ token nào sinh ra trước mốc này đều chết.
     *
     * Lưu ý: Nếu Redis không trả lời được (lỗi mạng/chết), hàm ném lỗi 500. Hệ thống thà từ chối phục vụ
     * còn hơn để lọt một token đã bị thu hồi (Fail-closed).
     */
    public boolean isRevoked(AuthPrincipal p) {
        // 1. Kiểm tra cấp độ thiết bị (bị đăng xuất riêng lẻ)
        if (Boolean.TRUE.equals(redis.hasKey(FAMILY + p.familyId()))) {
            return true;
        }

        // 2. Kiểm tra cấp độ toàn cục (đổi mật khẩu, khóa tài khoản...)
        // Dùng "<" (nhỏ hơn hẳn), không dùng "<=": khi đổi mật khẩu ta vừa ghi mốc thu hồi vừa cấp token MỚI ngay
        // sau đó; nếu hai việc rơi vào cùng một mili giây thì "<=" sẽ chặn nhầm chính token mới đó.
        String before = redis.opsForValue().get(USER_BEFORE + p.userId());
        return before != null && p.issuedAtMs() < Long.parseLong(before);
    }
}

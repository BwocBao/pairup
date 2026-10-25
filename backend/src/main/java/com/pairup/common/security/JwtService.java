package com.pairup.common.security;

import com.pairup.user.entity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Tạo và đọc access token (JWT).
 * Một JWT gồm 3 phần cách nhau bằng dấu chấm: header.payload.chữ-ký.
 * - payload (sub, role, fid, exp...) chỉ được mã hóa Base64, AI CŨNG ĐỌC ĐƯỢC: đừng bỏ thông tin nhạy cảm vào.
 * - chữ ký tạo bằng khóa bí mật (pairup.jwt.secret): sửa payload thì chữ ký sai, server từ chối.
 */
@Service
public class JwtService {

    private final SecretKey key;
    private final Duration accessTtl;

    public JwtService(@Value("${pairup.jwt.secret}") String secret,
                      @Value("${pairup.jwt.access-token-ttl}") Duration accessTtl) {
        // Khóa ký phải đủ dài (>= 256 bit = 32 byte) thì thuật toán HMAC-SHA mới an toàn. Chặn ngay lúc khởi động
        // để không thể vô tình chạy với khóa yếu. Keys.hmacShaKeyFor tự chọn HS256/384/512 theo độ dài khóa.
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("pairup.jwt.secret phải dài ít nhất 32 ký tự");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.accessTtl = accessTtl;
    }

    /**
     * Tạo access token (sống 15 phút) cho user, gắn với một "họ" (thiết bị). Các claim:
     * jti = mã duy nhất của token; sub = id người dùng; role = quyền; fid = họ refresh token
     * (để biết đăng xuất thiết bị nào); ts = thời điểm cấp tính bằng mili giây (dùng để thu hồi
     * "mọi token cấp trước thời điểm X"); exp = hạn dùng.
     */
    public String generateAccessToken(User user, UUID familyId) {
        Instant now = Instant.now();
        return Jwts.builder()
                .id(UUID.randomUUID().toString())              // jti
                .subject(user.getId().toString())
                .claim("role", user.getRole())
                .claim("fid", familyId.toString())             // họ refresh token = thiết bị
                .claim("ts", now.toEpochMilli())               // mốc chính xác đến mili giây
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(accessTtl)))
                .signWith(key)
                .compact();
    }

    public long accessTtlSeconds() {
        return accessTtl.toSeconds();
    }

    /**
     * Đọc và kiểm tra một access token: kiểm tra chữ ký và hạn dùng, rồi gói các claim thành AuthPrincipal.
     * Token sai chữ ký, hết hạn hoặc hỏng đều trả về rỗng (không ném lỗi), người gọi coi như "chưa đăng nhập".
     */
    public Optional<AuthPrincipal> parse(String token) {
        try {
            // parseSignedClaims kiểm tra CHỮ KÝ (sai khóa/bị sửa thì ném lỗi) và HẠN DÙNG (hết hạn thì ném lỗi),
            // rồi mới đưa nội dung (claims) cho ta đọc. Không bao giờ đọc nội dung trước khi kiểm tra chữ ký.
            Claims c = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            return Optional.of(new AuthPrincipal(
                    Long.valueOf(c.getSubject()),
                    c.get("role", String.class),
                    UUID.fromString(c.get("fid", String.class)),
                    c.getId(),
                    c.get("ts", Long.class),
                    c.getExpiration().toInstant()));
        } catch (JwtException | IllegalArgumentException | NullPointerException e) {
            return Optional.empty();
        }
    }
}
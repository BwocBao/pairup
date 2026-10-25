package com.pairup.support;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

/** Dựng access token GIẢ (đủ claim như token thật) để thử các kiểu giả mạo: khóa lạ, hết hạn, không chữ ký. */
public final class TokenForge {

    private TokenForge() {
    }

    /**
     * @param signingSecret khóa ký; null = không ký (token "alg: none")
     * @param expires       thời điểm hết hạn (đặt trong quá khứ để có token đã hết hạn)
     */
    public static String forge(long userId, String signingSecret, Instant expires) {
        var b = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(String.valueOf(userId))
                .claim("role", "USER")
                .claim("fid", UUID.randomUUID().toString())
                .claim("ts", System.currentTimeMillis())
                .issuedAt(new Date())
                .expiration(Date.from(expires));
        if (signingSecret != null) {
            b.signWith(Keys.hmacShaKeyFor(signingSecret.getBytes(StandardCharsets.UTF_8)));
        }
        return b.compact();
    }
}

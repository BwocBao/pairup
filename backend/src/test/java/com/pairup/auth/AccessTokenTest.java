package com.pairup.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.IntegrationTest;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;

/**
 * Bộ lọc JWT (JwtAuthFilter + SecurityConfig): chỉ access token đúng chữ ký, còn hạn, chưa bị thu hồi mới qua được.
 * Dùng GET /api/users/me làm đường cần đăng nhập. Token giả được dựng bằng chính thư viện jjwt.
 */
class AccessTokenTest extends IntegrationTest {

    @Value("${pairup.jwt.secret}") String secret;

    /** Dựng một token với đủ claim như server, cho phép đổi khóa ký / hạn dùng để thử các kiểu giả mạo. */
    private String forge(long userId, String signingSecret, Instant expires) {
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
        return b.compact();                            // không có khóa => token "alg: none" (không chữ ký)
    }

    @Test
    @DisplayName("Không có token: 401")
    void noToken() {
        assertThat(api.get("/api/users/me").status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Token đúng: 200 và đúng người")
    void validToken() {
        var acc = newVerifiedAccount();
        var r = me(acc.accessToken());
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.email")).isEqualTo(acc.email());
    }

    @Test
    @DisplayName("Token rác, sai kiểu Authorization, hoặc để trống: 401")
    void garbage() {
        assertThat(me("abc").status()).isEqualTo(401);
        assertThat(me("a.b.c").status()).isEqualTo(401);
        assertThat(me("").status()).isEqualTo(401);
        var acc = newVerifiedAccount();
        var basic = api.send("GET", "/api/users/me", null, null, Map.of("Authorization", "Basic " + acc.accessToken()));
        assertThat(basic.status()).isEqualTo(401);
        var noScheme = api.send("GET", "/api/users/me", null, null, Map.of("Authorization", acc.accessToken()));
        assertThat(noScheme.status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Sửa dù một ký tự của chữ ký: 401")
    void tamperedSignature() {
        var acc = newVerifiedAccount();
        String t = acc.accessToken();
        // Đổi ký tự ĐẦU của chữ ký, không phải ký tự cuối: chữ ký HS256 dài 43 ký tự base64url, ký tự cuối chỉ mang 4 bit hữu ích (2 bit còn lại bị bỏ),
        // nên đổi "B" thành "A" ở cuối đôi khi cho ra cùng chữ ký và token vẫn hợp lệ (test chập chờn khoảng 3 lần trong 16).
        int signature = t.lastIndexOf('.') + 1;
        String bad = t.substring(0, signature) + (t.charAt(signature) == 'A' ? 'B' : 'A') + t.substring(signature + 1);
        assertThat(me(bad).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Sửa nội dung (đổi người dùng) nhưng giữ chữ ký cũ: 401")
    void tamperedPayload() {
        var acc = newVerifiedAccount();
        var other = newVerifiedAccount();
        String[] mine = acc.accessToken().split("\\.");
        String[] theirs = other.accessToken().split("\\.");
        String spliced = mine[0] + "." + theirs[1] + "." + mine[2];
        assertThat(me(spliced).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Token ký bằng khóa khác: 401")
    void wrongKey() {
        var acc = newVerifiedAccount();
        String fake = forge(userId(acc.email()), "khoa-khac-hoan-toan-khoa-khac-hoan-toan-0123456789",
                Instant.now().plus(Duration.ofMinutes(10)));
        assertThat(me(fake).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Token đúng khóa (kiểm chứng bằng test này) nhưng đã hết hạn: 401")
    void expired() {
        var acc = newVerifiedAccount();
        long id = userId(acc.email());
        String live = forge(id, secret, Instant.now().plus(Duration.ofMinutes(10)));
        String dead = forge(id, secret, Instant.now().minus(Duration.ofMinutes(1)));

        assertThat(me(live).status()).as("token dựng đúng khóa phải dùng được (kiểm tra bộ dựng token)").isEqualTo(200);
        assertThat(me(dead).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Token không chữ ký (alg=none): 401")
    void algNone() {
        var acc = newVerifiedAccount();
        String unsigned = forge(userId(acc.email()), null, Instant.now().plus(Duration.ofMinutes(10)));
        assertThat(me(unsigned).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Token còn hợp lệ nhưng tài khoản đã bị xóa: 401 chứ không phải 500")
    void userDeleted() {
        var acc = newVerifiedAccount();
        jdbc.update("delete from users where email = ?", acc.email());
        assertThat(me(acc.accessToken()).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Các đường công khai mở được không cần token, đường còn lại đòi đăng nhập")
    void publicVersusProtected() {
        assertThat(api.get("/actuator/health").status()).isEqualTo(200);
        // đường cần đăng nhập
        for (String path : new String[] {"/api/users/me", "/api/users/me/settings", "/api/users/me/sessions"}) {
            assertThat(api.get(path).status()).as("GET %s", path).isEqualTo(401);
        }
        assertThat(api.put("/api/users/me", "{}", null).status()).isEqualTo(401);
        assertThat(api.put("/api/users/me/password", "{}", null).status()).isEqualTo(401);
        assertThat(api.put("/api/users/me/settings", "{}", null).status()).isEqualTo(401);
        assertThat(api.delete("/api/users/me/sessions/" + UUID.randomUUID(), null).status()).isEqualTo(401);
        assertThat(api.post("/api/auth/logout", "{}").status()).isEqualTo(401);
        assertThat(api.post("/api/auth/logout-all", "{}").status()).isEqualTo(401);
    }
}

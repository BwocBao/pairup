package com.pairup.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.IntegrationTest;
import com.pairup.support.Json;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** POST /api/auth/login: đăng nhập, lỗi không lộ thông tin, tài khoản khóa / chưa xác nhận, nội dung token. */
class LoginTest extends IntegrationTest {

    @Test
    @DisplayName("Đăng nhập đúng: 200, token, hồ sơ; không lộ mật khẩu hay bản băm")
    void loginSucceeds() {
        var acc = newVerifiedAccount();

        var r = loginRaw(acc.email(), acc.password(), "Pixel 8");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<Integer>at("$.expiresIn")).isEqualTo(900);
        assertThat(r.<String>at("$.accessToken")).isNotBlank();
        assertThat(r.<String>at("$.refreshToken")).hasSize(43);
        assertThat(r.<String>at("$.user.email")).isEqualTo(acc.email());
        assertThat(r.<String>at("$.user.level")).isEqualTo("B1");
        assertThat(r.<java.util.List<String>>at("$.user.goals")).containsExactly("TRAVEL");
        assertThat(r.<Integer>at("$.user.dailyGoalMinutes")).isEqualTo(10);
        assertThat(r.body()).doesNotContainIgnoringCase("password").doesNotContain("$2");
    }

    @Test
    @DisplayName("Email không phân biệt chữ hoa/thường khi đăng nhập")
    void emailCaseInsensitive() {
        var acc = newVerifiedAccount();
        assertThat(loginRaw(acc.email().toUpperCase(), acc.password(), "D").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Sai mật khẩu và email lạ: cùng 401, cùng mã, cùng thông báo (không lộ email nào có thật)")
    void sameErrorForWrongPasswordAndUnknownEmail() {
        var acc = newVerifiedAccount();

        var wrongPw = loginRaw(acc.email(), "Sai12345", "D");
        var unknown = loginRaw("khongco@test.com", PASSWORD, "D");

        assertThat(wrongPw.status()).isEqualTo(401);
        assertThat(unknown.status()).isEqualTo(401);
        assertThat(wrongPw.code()).isEqualTo("INVALID_CREDENTIALS");
        assertThat(unknown.code()).isEqualTo("INVALID_CREDENTIALS");
        assertThat(wrongPw.message()).isEqualTo(unknown.message());
    }

    @Test
    @DisplayName("Chưa xác nhận email: mật khẩu đúng thì 403 EMAIL_NOT_VERIFIED, mật khẩu sai vẫn 401 (không lộ)")
    void unverifiedEmail() {
        String email = newEmail();
        register(email, PASSWORD);

        var right = loginRaw(email, PASSWORD, "D");
        assertThat(right.status()).isEqualTo(403);
        assertThat(right.code()).isEqualTo("EMAIL_NOT_VERIFIED");

        var wrong = loginRaw(email, "Sai12345", "D");
        assertThat(wrong.status()).isEqualTo(401);
        assertThat(wrong.code()).isEqualTo("INVALID_CREDENTIALS");
    }

    @Test
    @DisplayName("Tài khoản bị khóa: mật khẩu đúng thì 403 ACCOUNT_BANNED, mật khẩu sai vẫn 401")
    void bannedAccount() {
        var acc = newVerifiedAccount();
        jdbc.update("update users set status = 'BANNED' where email = ?", acc.email());

        var right = loginRaw(acc.email(), acc.password(), "D");
        assertThat(right.status()).isEqualTo(403);
        assertThat(right.code()).isEqualTo("ACCOUNT_BANNED");
        assertThat(loginRaw(acc.email(), "Sai12345", "D").status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Thiếu hoặc rỗng email/mật khẩu: 400")
    void missingFields() {
        assertThat(api.post("/api/auth/login", Json.of("email", "a@test.com")).status()).isEqualTo(400);
        assertThat(api.post("/api/auth/login", Json.of("password", PASSWORD)).status()).isEqualTo(400);
        assertThat(api.post("/api/auth/login", Json.of("email", "", "password", "")).status()).isEqualTo(400);
        assertThat(api.post("/api/auth/login", "{}").status()).isEqualTo(400);
    }

    @Test
    @DisplayName("Access token mang đúng người dùng, quyền, họ thiết bị, hạn 15 phút; mỗi lần đăng nhập là một họ mới")
    void accessTokenClaims() {
        var acc = newVerifiedAccount();
        var a = login(acc, "May A");
        var b = login(acc, "May B");

        var pa = jwtService.parse(a.accessToken()).orElseThrow();
        var pb = jwtService.parse(b.accessToken()).orElseThrow();

        assertThat(pa.userId()).isEqualTo(userId(acc.email()));
        assertThat(pa.role()).isEqualTo("USER");
        assertThat(pa.familyId()).isNotEqualTo(pb.familyId());
        assertThat(Duration.between(Instant.now(), pa.expiresAt()).toSeconds()).isBetween(880L, 900L);
        assertThat(pa.jti()).isNotEqualTo(pb.jti());
    }

    @Test
    @DisplayName("CSDL chỉ lưu bản băm SHA-256 của refresh token, kèm tên thiết bị")
    void refreshTokenStoredHashed() {
        var acc = newVerifiedAccount();
        var phone = login(acc, "Pixel 8");

        String hash = sha256(phone.refreshToken());
        var row = jdbc.queryForMap("select * from refresh_token where token_hash = ?", hash);
        assertThat(row.get("device_name")).isEqualTo("Pixel 8");
        assertThat(row.get("user_id")).isEqualTo(userId(acc.email()));
        assertThat(row.get("used_at")).isNull();
        assertThat(row.get("revoked_at")).isNull();
        assertThat(jdbc.queryForObject("select count(*) from refresh_token where token_hash = ?", Integer.class,
                phone.refreshToken())).as("không có dòng nào lưu chuỗi gốc").isZero();
    }
}

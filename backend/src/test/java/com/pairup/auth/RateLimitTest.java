package com.pairup.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.Api;
import com.pairup.support.IntegrationTest;
import com.pairup.support.Json;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Giới hạn tần suất (RateLimiter, đếm trong Redis). Ngưỡng lấy từ application.yaml: đăng ký 5/giờ/IP,
 * đăng nhập 10/15 phút/email và 30/15 phút/IP, làm mới 60/phút/IP, gửi mã 10/giờ/IP, nhập mã 30/15 phút/IP.
 * Mọi yêu cầu trong test đến từ cùng một IP (127.0.0.1) nên bộ đếm theo IP gom chung.
 */
class RateLimitTest extends IntegrationTest {

    private List<Integer> statuses(int times, java.util.function.IntFunction<Api.Resp> call) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < times; i++) {
            out.add(call.apply(i).status());
        }
        return out;
    }

    @Test
    @DisplayName("Đăng nhập: 10 lần/email trong 15 phút; lần 11 bị 429 kể cả khi mật khẩu ĐÚNG; email khác không bị ảnh hưởng")
    void loginPerEmail() {
        var acc = newVerifiedAccount();
        var other = newVerifiedAccount();

        var results = statuses(12, i -> loginRaw(acc.email(), "Sai12345", "D"));

        assertThat(results.subList(0, 10)).containsOnly(401);
        assertThat(results.subList(10, 12)).containsOnly(429);
        var blocked = loginRaw(acc.email(), acc.password(), "D");
        assertThat(blocked.status()).as("đúng mật khẩu nhưng đang bị chặn").isEqualTo(429);
        assertThat(blocked.code()).isEqualTo("TOO_MANY_REQUESTS");
        assertThat(loginRaw(other.email(), other.password(), "D").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Đăng nhập: email viết hoa/thường được tính CHUNG một bộ đếm")
    void loginCounterIgnoresCase() {
        var acc = newVerifiedAccount();
        for (int i = 0; i < 5; i++) {
            loginRaw(acc.email(), "Sai12345", "D");
            loginRaw(acc.email().toUpperCase(), "Sai12345", "D");
        }
        assertThat(loginRaw(acc.email(), "Sai12345", "D").status()).isEqualTo(429);
    }

    @Test
    @DisplayName("Đăng nhập: 30 lần/IP trong 15 phút dù đổi email liên tục; lần 31 bị 429")
    void loginPerIp() {
        var results = statuses(32, i -> loginRaw("nguoila" + i + "@test.com", PASSWORD, "D"));

        assertThat(results.subList(0, 30)).containsOnly(401);
        assertThat(results.subList(30, 32)).containsOnly(429);
    }

    @Test
    @DisplayName("Bộ đếm có hạn sống (INCR + EXPIRE): khóa không tồn tại mãi trong Redis")
    void counterHasTtl() {
        var acc = newVerifiedAccount();
        loginRaw(acc.email(), "Sai12345", "D");

        Long emailTtl = redis.getExpire("rl:login:email:" + acc.email());
        Long ipTtl = redis.getExpire("rl:login:ip:127.0.0.1");
        assertThat(emailTtl).as("khóa đếm theo email").isBetween(1L, 900L);
        assertThat(ipTtl).as("khóa đếm theo IP").isBetween(1L, 900L);
    }

    @Test
    @DisplayName("Khi bộ đếm hết hạn (xóa khóa), lại được thử tiếp")
    void limitResetsWhenWindowEnds() {
        var acc = newVerifiedAccount();
        statuses(11, i -> loginRaw(acc.email(), "Sai12345", "D"));
        assertThat(loginRaw(acc.email(), acc.password(), "D").status()).isEqualTo(429);

        clearRateLimit("rl:login:*");                       // tương đương Redis tự xóa khóa sau 15 phút

        assertThat(loginRaw(acc.email(), acc.password(), "D").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Đăng ký: 5 lần/IP/giờ; lần 6 bị 429 và không tạo tài khoản")
    void registerPerIp() {
        List<String> emails = new ArrayList<>();
        var results = statuses(7, i -> {
            String e = newEmail();
            emails.add(e);
            return register(e, PASSWORD);
        });

        assertThat(results.subList(0, 5)).containsOnly(201);
        assertThat(results.subList(5, 7)).containsOnly(429);
        assertThat(countUsers(emails.get(5))).isZero();
        assertThat(countUsers(emails.get(0))).isEqualTo(1);
    }

    @Test
    @DisplayName("Làm mới token: 60 lần/phút/IP; lần 61 bị 429")
    void refreshPerMinute() {
        var results = statuses(62, i -> refresh("token-bay-" + i));

        assertThat(results.subList(0, 60)).containsOnly(401);
        assertThat(results.subList(60, 62)).containsOnly(429);
    }

    @Test
    @DisplayName("Xin mã quên mật khẩu: 10 lần/IP/giờ (đổi email mỗi lần để tránh giới hạn theo email); lần 11 bị 429")
    void codeSendPerIp() {
        var results = statuses(12, i -> api.post("/api/auth/forgot-password", Json.of("email", "ai" + i + "@test.com")));

        assertThat(results.subList(0, 10)).containsOnly(204);
        assertThat(results.subList(10, 12)).containsOnly(429);
    }

    @Test
    @DisplayName("Nhập mã: 30 lần/IP/15 phút (chặn kẻ xin mã cho nhiều email rồi thử từng cái); lần 31 bị 429")
    void codeVerifyPerIp() {
        var results = statuses(32, i -> api.post("/api/auth/verify-reset-code",
                Json.of("email", "ai" + i + "@test.com", "code", "123456")));

        assertThat(results.subList(0, 30)).containsOnly(400);
        assertThat(results.subList(30, 32)).containsOnly(429);
    }

    @Test
    @DisplayName("Đặt lại mật khẩu bằng resetToken cũng bị tính vào giới hạn 30 lần/IP/15 phút")
    void resetPasswordPerIp() {
        var results = statuses(32, i -> api.post("/api/auth/reset-password",
                Json.of("resetToken", "token-bay-" + i, "newPassword", NEW_PASSWORD)));

        assertThat(results.subList(0, 30)).containsOnly(400);
        assertThat(results.subList(30, 32)).containsOnly(429);
    }
}

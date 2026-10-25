package com.pairup.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.Api;
import com.pairup.support.IntegrationTest;
import com.pairup.support.Json;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Xác nhận email sau đăng ký: POST /api/auth/verify-email và /api/auth/resend-verification. */
class EmailVerificationTest extends IntegrationTest {

    private Api.Resp resend(String email) {
        return api.post("/api/auth/resend-verification", Json.of("email", email));
    }

    private int attemptsOfLatestCode(String email) {
        return jdbc.queryForObject("select attempts from email_code where user_id = ? order by id desc limit 1",
                Integer.class, userId(email));
    }

    // ------------------------------------------------------------------ nhập mã

    @Test
    @DisplayName("Nhập mã đúng: 200, xác nhận email và ĐĂNG NHẬP LUÔN (có token dùng được)")
    void verifySucceedsAndSignsIn() {
        String email = newEmail();
        register(email, PASSWORD);

        var r = verifyEmail(email, awaitCode(email), "Pixel 8");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.user.email")).isEqualTo(email);
        assertThat(me(r.at("$.accessToken")).status()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select email_verified from users where email = ?", Boolean.class, email)).isTrue();
        assertThat(jdbc.queryForObject("select device_name from refresh_token where user_id = ?", String.class,
                userId(email))).isEqualTo("Pixel 8");
        assertThat(loginRaw(email, PASSWORD, "D").status()).isEqualTo(200);
        assertThat(register(email, PASSWORD).status()).as("giờ email đã thuộc tài khoản xác nhận").isEqualTo(409);
    }

    @Test
    @DisplayName("Mã chỉ dùng được MỘT lần")
    void codeIsSingleUse() {
        String email = newEmail();
        register(email, PASSWORD);
        String code = awaitCode(email);

        assertThat(verifyEmail(email, code, "D").status()).isEqualTo(200);

        var again = verifyEmail(email, code, "D");
        assertThat(again.status()).isEqualTo(400);
        assertThat(again.code()).isEqualTo("INVALID_CODE");
    }

    @Test
    @DisplayName("Nhập mã sai: 400 INVALID_CODE và số lần sai được LƯU (không bị hoàn tác khi ném lỗi)")
    void wrongCodeCountsAttempts() {
        String email = newEmail();
        register(email, PASSWORD);
        String code = awaitCode(email);

        var r = verifyEmail(email, wrongCodeFor(code), "D");

        assertThat(r.status()).isEqualTo(400);
        assertThat(r.code()).isEqualTo("INVALID_CODE");
        assertThat(attemptsOfLatestCode(email)).isEqualTo(1);
        verifyEmail(email, wrongCodeFor(code), "D");
        assertThat(attemptsOfLatestCode(email)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select email_verified from users where email = ?", Boolean.class, email)).isFalse();
    }

    @Test
    @DisplayName("Sai 5 lần thì mã bị hủy: nhập đúng cũng không được, phải xin mã mới")
    void tooManyWrongAttemptsCancelsCode() {
        String email = newEmail();
        register(email, PASSWORD);
        String code = awaitCode(email);

        for (int i = 0; i < 5; i++) {
            assertThat(verifyEmail(email, wrongCodeFor(code), "D").status()).isEqualTo(400);
        }
        assertThat(verifyEmail(email, code, "D").status()).as("mã đúng nhưng đã bị hủy").isEqualTo(400);

        skipCodeCooldown();
        int before = mail.count(email);
        assertThat(resend(email).status()).isEqualTo(204);
        String fresh = awaitCode(email, before);
        assertThat(verifyEmail(email, fresh, "D").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Mã hết hạn (10 phút): 400; xin mã mới thì dùng được")
    void expiredCode() {
        String email = newEmail();
        register(email, PASSWORD);
        String code = awaitCode(email);
        long ttl = jdbc.queryForObject(
                "select extract(epoch from (expires_at - created_at)) from email_code limit 1", Long.class);
        assertThat(ttl).isEqualTo(600);

        jdbc.update("update email_code set expires_at = now() - interval '1 second'");
        assertThat(verifyEmail(email, code, "D").status()).isEqualTo(400);

        skipCodeCooldown();
        int before = mail.count(email);
        resend(email);
        assertThat(verifyEmail(email, awaitCode(email, before), "D").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Mã sai định dạng (5 số, có chữ, rỗng) hoặc thiếu email: 400 VALIDATION_ERROR, không tính lần sai")
    void malformedCode() {
        String email = newEmail();
        register(email, PASSWORD);
        awaitCode(email);

        for (String bad : new String[] {"12345", "1234567", "abcdef", "12 456", ""}) {
            var r = verifyEmail(email, bad, "D");
            assertThat(r.status()).as("mã '%s'", bad).isEqualTo(400);
            assertThat(r.code()).isEqualTo("VALIDATION_ERROR");
        }
        assertThat(attemptsOfLatestCode(email)).isZero();
        assertThat(api.post("/api/auth/verify-email", Json.of("code", "123456")).status()).isEqualTo(400);
    }

    @Test
    @DisplayName("Nhập đồng thời: 5 yêu cầu cùng mã ĐÚNG, đúng 1 cái thành công (mã dùng một lần, có khóa dòng)")
    void concurrentCorrectCodeOnlyOnce() throws Exception {
        String email = newEmail();
        register(email, PASSWORD);
        String code = awaitCode(email);

        var results = runConcurrently(5, () -> verifyEmail(email, code, "D"));

        assertThat(results.stream().filter(r -> r.status() == 200).count()).isEqualTo(1);
        assertThat(results).extracting(Api.Resp::status).containsOnly(200, 400);
        assertThat(jdbc.queryForObject("select count(*) from refresh_token where user_id = ?", Integer.class,
                userId(email))).as("chỉ một phiên được mở").isEqualTo(1);
    }

    @Test
    @DisplayName("Nhập đồng thời 10 mã SAI: số lần sai dừng đúng ở 5 (không bị mất lượt đếm), mã bị hủy, không lỗi 500")
    void concurrentWrongCodesAreCounted() throws Exception {
        String email = newEmail();
        register(email, PASSWORD);
        String code = awaitCode(email);

        var results = runConcurrently(10, () -> verifyEmail(email, wrongCodeFor(code), "D"));

        assertThat(results).extracting(Api.Resp::status).containsOnly(400);
        assertThat(attemptsOfLatestCode(email)).isEqualTo(5);
        assertThat(verifyEmail(email, code, "D").status()).as("mã đã bị hủy").isEqualTo(400);
    }

    // ------------------------------------------------------------------ gửi lại mã

    @Test
    @DisplayName("Gửi lại NGAY (trong 60 giây): 429; sau giãn cách: 204 và mã cũ hết tác dụng, mã mới dùng được")
    void resendCooldownAndInvalidatesOldCode() {
        String email = newEmail();
        register(email, PASSWORD);
        String first = awaitCode(email);

        var tooSoon = resend(email);
        assertThat(tooSoon.status()).isEqualTo(429);
        assertThat(tooSoon.code()).isEqualTo("TOO_MANY_REQUESTS");

        skipCodeCooldown();
        assertThat(resend(email).status()).isEqualTo(204);
        String second = awaitCode(email, 1);

        assertThat(verifyEmail(email, first, "D").status()).as("mã cũ").isEqualTo(400);
        assertThat(jdbc.queryForObject("select count(*) from email_code where used_at is null", Integer.class))
                .as("chỉ còn đúng 1 mã đang mở").isEqualTo(1);
        // lưu ý: nếu mã mới tình cờ trùng mã cũ thì dòng trên không đúng, xác suất 1/1.000.000
        assertThat(verifyEmail(email, second, "D").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Gửi lại cho email không tồn tại hoặc đã xác nhận: vẫn 204, KHÔNG gửi email nào")
    void resendForUnknownOrVerifiedSendsNothing() {
        var acc = newVerifiedAccount();
        String unknown = newEmail();
        int beforeVerified = mail.count(acc.email());
        skipCodeCooldown();

        assertThat(resend(unknown).status()).isEqualTo(204);
        assertThat(resend(acc.email()).status()).isEqualTo(204);

        assertThat(noNewMail(unknown, 0)).isTrue();
        assertThat(noNewMail(acc.email(), beforeVerified)).isTrue();
    }

    @Test
    @DisplayName("Giới hạn 3 mã/giờ/email: đăng ký + 2 lần gửi lại qua, lần gửi lại thứ 3 bị 429")
    void threeCodesPerHour() {
        String email = newEmail();
        register(email, PASSWORD);

        skipCodeCooldown();
        assertThat(resend(email).status()).isEqualTo(204);
        skipCodeCooldown();
        assertThat(resend(email).status()).isEqualTo(204);
        skipCodeCooldown();

        var blocked = resend(email);
        assertThat(blocked.status()).isEqualTo(429);
        assertThat(blocked.code()).isEqualTo("TOO_MANY_REQUESTS");
        awaitMailIdle();
        assertThat(mail.count(email)).isEqualTo(3);
    }

    // ------------------------------------------------------------------ đăng ký lại khi đang chờ xác nhận

    @Test
    @DisplayName("Đăng ký lại bằng email đang CHỜ xác nhận: ghi đè dữ liệu chờ (mật khẩu, tên), mã cũ hết tác dụng, vẫn 1 tài khoản")
    void reRegisterOverwritesPendingAccount() {
        String email = newEmail();
        register(email, PASSWORD);
        String firstCode = awaitCode(email);
        skipCodeCooldown();

        var again = api.post("/api/auth/register", Json.of("email", email, "password", NEW_PASSWORD,
                "displayName", "Ten Moi", "level", "C1"));
        assertThat(again.status()).isEqualTo(201);
        String secondCode = awaitCode(email, 1);

        assertThat(countUsers(email)).isEqualTo(1);
        assertThat(verifyEmail(email, firstCode, "D").status()).as("mã của lần đăng ký đầu").isEqualTo(400);
        assertThat(verifyEmail(email, secondCode, "D").status()).isEqualTo(200);
        assertThat(loginRaw(email, PASSWORD, "D").status()).as("mật khẩu cũ").isEqualTo(401);
        assertThat(loginRaw(email, NEW_PASSWORD, "D").status()).as("mật khẩu mới").isEqualTo(200);
        assertThat(me(loginRaw(email, NEW_PASSWORD, "D").<String>at("$.accessToken")).<String>at("$.displayName"))
                .isEqualTo("Ten Moi");
    }

    @Test
    @DisplayName("Đăng ký lại ngay (trong 60 giây) khi đang chờ: 429, dữ liệu chờ KHÔNG bị ghi đè")
    void reRegisterTooSoonDoesNotOverwrite() {
        String email = newEmail();
        register(email, PASSWORD);
        awaitCode(email);

        var again = api.post("/api/auth/register", Json.of("email", email, "password", NEW_PASSWORD,
                "displayName", "Ten Khac", "level", "C1"));

        assertThat(again.status()).isEqualTo(429);
        assertThat(jdbc.queryForObject("select display_name from users where email = ?", String.class, email))
                .isEqualTo("Ten Test");
    }

    // ------------------------------------------------------------------ tiện ích

    private java.util.List<Api.Resp> runConcurrently(int n, java.util.concurrent.Callable<Api.Resp> job) throws Exception {
        var pool = java.util.concurrent.Executors.newFixedThreadPool(n);
        try {
            var jobs = new java.util.ArrayList<java.util.concurrent.Callable<Api.Resp>>();
            for (int i = 0; i < n; i++) {
                jobs.add(job);
            }
            var out = new java.util.ArrayList<Api.Resp>();
            for (var f : pool.invokeAll(jobs)) {
                out.add(f.get());
            }
            return out;
        } finally {
            pool.shutdownNow();
        }
    }
}

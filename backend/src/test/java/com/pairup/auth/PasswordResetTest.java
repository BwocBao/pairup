package com.pairup.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.Api;
import com.pairup.support.IntegrationTest;
import com.pairup.support.Json;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Quên mật khẩu 3 bước: forgot-password (xin mã) -> verify-reset-code (nhận resetToken) -> reset-password. */
class PasswordResetTest extends IntegrationTest {

    private Api.Resp forgot(String email) {
        return api.post("/api/auth/forgot-password", Json.of("email", email));
    }

    private Api.Resp verifyReset(String email, String code) {
        return api.post("/api/auth/verify-reset-code", Json.of("email", email, "code", code));
    }

    private Api.Resp reset(String token, String newPassword) {
        return api.post("/api/auth/reset-password", Json.of("resetToken", token, "newPassword", newPassword));
    }

    /** Chạy hai bước đầu, trả resetToken. */
    private String resetTokenFor(String email) {
        skipCodeCooldown();
        int before = mail.count(email);
        assertThat(forgot(email).status()).isEqualTo(204);
        var r = verifyReset(email, awaitCode(email, before));
        assertThat(r.status()).isEqualTo(200);
        return r.at("$.resetToken");
    }

    @Test
    @DisplayName("Luồng đầy đủ: đặt mật khẩu mới được; mật khẩu cũ hết dùng; MỌI phiên cũ bị đăng xuất")
    void fullFlow() {
        var acc = newVerifiedAccount();
        var phone = login(acc, "Phone");
        var laptop = login(acc, "Laptop");

        int before = mail.count(acc.email());
        assertThat(forgot(acc.email()).status()).isEqualTo(204);
        String code = awaitCode(acc.email(), before);
        assertThat(mail.to(acc.email()).get(before).subject()).contains("đặt lại mật khẩu");

        var verified = verifyReset(acc.email(), code);
        assertThat(verified.status()).isEqualTo(200);
        assertThat(verified.<Integer>at("$.expiresInSeconds")).isEqualTo(600);
        String token = verified.at("$.resetToken");
        assertThat(token).hasSizeGreaterThanOrEqualTo(40);

        assertThat(reset(token, NEW_PASSWORD).status()).isEqualTo(204);

        assertThat(loginRaw(acc.email(), PASSWORD, "D").status()).as("mật khẩu cũ").isEqualTo(401);
        assertThat(loginRaw(acc.email(), NEW_PASSWORD, "D").status()).as("mật khẩu mới").isEqualTo(200);
        assertThat(me(phone.accessToken()).status()).as("access token cũ").isEqualTo(401);
        assertThat(me(laptop.accessToken()).status()).isEqualTo(401);
        assertThat(me(acc.accessToken()).status()).isEqualTo(401);
        assertThat(refresh(phone.refreshToken()).status()).as("refresh token cũ").isEqualTo(401);
        assertThat(refresh(laptop.refreshToken()).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Đặt lại trùng mật khẩu cũ: 400, token còn nguyên (đặt mật khẩu khác được ngay), chưa đổi gì nên phiên cũ chưa bị đăng xuất")
    void reusingTheOldPasswordIsRejectedAndKeepsTheToken() {
        var acc = newVerifiedAccount();
        String token = resetTokenFor(acc.email());

        var same = reset(token, PASSWORD);
        assertThat(same.status()).isEqualTo(400);
        assertThat(same.<String>at("$.code")).isEqualTo("VALIDATION_ERROR");
        assertThat(same.<String>at("$.message")).contains("khác mật khẩu cũ");
        assertThat(me(acc.accessToken()).status()).as("chưa đổi gì nên chưa bị đăng xuất").isEqualTo(200);
        assertThat(loginRaw(acc.email(), PASSWORD, "D").status()).as("mật khẩu cũ vẫn dùng được").isEqualTo(200);

        assertThat(reset(token, NEW_PASSWORD).status()).as("token còn nguyên sau lần bị từ chối").isEqualTo(204);
        assertThat(loginRaw(acc.email(), NEW_PASSWORD, "D").status()).isEqualTo(200);
        assertThat(reset(token, "Khac12345Zz").status()).as("dùng xong thì token hết hạn như cũ").isEqualTo(400);
    }

    @Test
    @DisplayName("Email không có tài khoản hoặc CHƯA xác nhận: vẫn 204 nhưng KHÔNG gửi email")
    void forgotForUnknownOrUnverifiedSendsNothing() {
        String unverified = newEmail();
        register(unverified, PASSWORD);
        awaitCode(unverified);
        int before = mail.count(unverified);
        String unknown = newEmail();
        skipCodeCooldown();

        assertThat(forgot(unknown).status()).isEqualTo(204);
        assertThat(forgot(unverified).status()).isEqualTo(204);

        assertThat(noNewMail(unknown, 0)).isTrue();
        assertThat(noNewMail(unverified, before)).isTrue();
    }

    @Test
    @DisplayName("Nhập mã sai: 400 INVALID_CODE; mã dùng xong không dùng lại được")
    void wrongAndReusedCode() {
        var acc = newVerifiedAccount();
        int before = mail.count(acc.email());
        forgot(acc.email());
        String code = awaitCode(acc.email(), before);

        var wrong = verifyReset(acc.email(), wrongCodeFor(code));
        assertThat(wrong.status()).isEqualTo(400);
        assertThat(wrong.code()).isEqualTo("INVALID_CODE");

        assertThat(verifyReset(acc.email(), code).status()).isEqualTo(200);
        assertThat(verifyReset(acc.email(), code).status()).as("dùng lại chính mã đó").isEqualTo(400);
    }

    @Test
    @DisplayName("Sai 5 lần thì mã quên mật khẩu bị hủy; nhập đúng sau đó vẫn 400")
    void fiveWrongCancelsCode() {
        var acc = newVerifiedAccount();
        int before = mail.count(acc.email());
        forgot(acc.email());
        String code = awaitCode(acc.email(), before);

        for (int i = 0; i < 5; i++) {
            assertThat(verifyReset(acc.email(), wrongCodeFor(code)).status()).isEqualTo(400);
        }

        assertThat(verifyReset(acc.email(), code).status()).isEqualTo(400);
    }

    @Test
    @DisplayName("resetToken: sai, rỗng, mật khẩu yếu đều bị từ chối; dùng một lần; không dùng lại được")
    void resetTokenRules() {
        var acc = newVerifiedAccount();
        String token = resetTokenFor(acc.email());

        assertThat(reset("khongphailatoken", NEW_PASSWORD).status()).isEqualTo(400);
        assertThat(reset(token, "abc").status()).as("mật khẩu yếu").isEqualTo(400);
        assertThat(api.post("/api/auth/reset-password", Json.of("newPassword", NEW_PASSWORD)).status()).isEqualTo(400);

        assertThat(reset(token, NEW_PASSWORD).status()).as("token vẫn dùng được sau khi bị từ chối do mật khẩu yếu").isEqualTo(204);
        var again = reset(token, "Another99");
        assertThat(again.status()).isEqualTo(400);
        assertThat(again.code()).isEqualTo("INVALID_CODE");
        assertThat(loginRaw(acc.email(), NEW_PASSWORD, "D").status()).as("lần dùng lại không đổi được mật khẩu").isEqualTo(200);
    }

    @Test
    @DisplayName("resetToken hết hạn (10 phút): 400 và bản băm bị xóa")
    void resetTokenExpires() {
        var acc = newVerifiedAccount();
        String token = resetTokenFor(acc.email());
        jdbc.update("update email_code set reset_token_expires_at = now() - interval '1 second'"
                + " where reset_token_hash is not null");

        var r = reset(token, NEW_PASSWORD);

        assertThat(r.status()).isEqualTo(400);
        assertThat(jdbc.queryForObject("select count(*) from email_code where reset_token_hash is not null",
                Integer.class)).isZero();
        assertThat(loginRaw(acc.email(), PASSWORD, "D").status()).as("mật khẩu không đổi").isEqualTo(200);
    }

    @Test
    @DisplayName("CSDL chỉ lưu SHA-256 của resetToken, không lưu chuỗi gốc")
    void resetTokenStoredHashed() {
        var acc = newVerifiedAccount();
        String token = resetTokenFor(acc.email());

        assertThat(jdbc.queryForObject("select count(*) from email_code where reset_token_hash = ?", Integer.class,
                sha256(token))).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from email_code where reset_token_hash = ?", Integer.class,
                token)).isZero();
    }

    @Test
    @DisplayName("Xin mã quên mật khẩu lần nữa: mã cũ hết tác dụng")
    void newForgotInvalidatesOldCode() {
        var acc = newVerifiedAccount();
        int n0 = mail.count(acc.email());
        forgot(acc.email());
        String first = awaitCode(acc.email(), n0);
        skipCodeCooldown();
        forgot(acc.email());
        String second = awaitCode(acc.email(), n0 + 1);

        assertThat(verifyReset(acc.email(), first).status()).isEqualTo(400);
        assertThat(verifyReset(acc.email(), second).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Tài khoản bị khóa: đặt lại mật khẩu xong vẫn không đăng nhập được (403)")
    void bannedStaysBanned() {
        var acc = newVerifiedAccount();
        String token = resetTokenFor(acc.email());
        jdbc.update("update users set status = 'BANNED' where email = ?", acc.email());

        assertThat(reset(token, NEW_PASSWORD).status()).isEqualTo(204);

        var r = loginRaw(acc.email(), NEW_PASSWORD, "D");
        assertThat(r.status()).isEqualTo(403);
        assertThat(r.code()).isEqualTo("ACCOUNT_BANNED");
    }

    @Test
    @DisplayName("Sau khi đặt lại, mật khẩu mới được băm BCrypt")
    void newPasswordHashed() {
        var acc = newVerifiedAccount();
        String token = resetTokenFor(acc.email());
        reset(token, NEW_PASSWORD);

        String hash = jdbc.queryForObject("select password_hash from users where email = ?", String.class, acc.email());
        assertThat(hash).startsWith("$2").doesNotContain(NEW_PASSWORD);
    }
}

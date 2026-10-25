package com.pairup.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.IntegrationTest;
import com.pairup.support.Json;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Tính chất bảo mật của mã email: cách lưu, không lộ email nào có thật, mã không dùng chéo người / mục đích. */
class EmailCodeSecurityTest extends IntegrationTest {

    @Test
    @DisplayName("CSDL lưu HMAC 64 ký tự hex, KHÔNG lưu mã gốc")
    void codeStoredAsHmac() {
        String email = newEmail();
        register(email, PASSWORD);
        String code = awaitCode(email);

        String stored = jdbc.queryForObject("select code_hash from email_code", String.class);

        assertThat(stored).matches("[0-9a-f]{64}").isNotEqualTo(code);
        assertThat(jdbc.queryForObject("select count(*) from email_code where code_hash like ?", Integer.class,
                "%" + code + "%")).as("mã gốc không nằm trong bản băm").isZero();
    }

    @Test
    @DisplayName("Nhập mã cho email lạ và nhập sai cho email thật cho CÙNG phản hồi (không dò được email nào có thật)")
    void verifyEmailDoesNotRevealWhichEmailsExist() {
        String real = newEmail();
        register(real, PASSWORD);
        String code = awaitCode(real);

        var unknown = verifyEmail(newEmail(), "123456", "D");
        var wrong = verifyEmail(real, wrongCodeFor(code), "D");

        assertThat(unknown.status()).isEqualTo(wrong.status()).isEqualTo(400);
        assertThat(unknown.code()).isEqualTo(wrong.code());
        assertThat(unknown.message()).isEqualTo(wrong.message());
    }

    @Test
    @DisplayName("Nhập mã quên mật khẩu cho email lạ / chưa xác nhận / sai mã: cùng phản hồi")
    void verifyResetCodeDoesNotRevealWhichEmailsExist() {
        var verified = newVerifiedAccount();
        int before = mail.count(verified.email());
        api.post("/api/auth/forgot-password", Json.of("email", verified.email()));
        String code = awaitCode(verified.email(), before);
        String pending = newEmail();
        register(pending, PASSWORD);

        var wrong = api.post("/api/auth/verify-reset-code", Json.of("email", verified.email(), "code", wrongCodeFor(code)));
        var unknown = api.post("/api/auth/verify-reset-code", Json.of("email", newEmail(), "code", "123456"));
        var unverified = api.post("/api/auth/verify-reset-code", Json.of("email", pending, "code", "123456"));

        for (var r : new com.pairup.support.Api.Resp[] {wrong, unknown, unverified}) {
            assertThat(r.status()).isEqualTo(400);
            assertThat(r.code()).isEqualTo("INVALID_CODE");
            assertThat(r.message()).isEqualTo(wrong.message());
        }
    }

    @Test
    @DisplayName("Mã của người này KHÔNG dùng được cho người kia")
    void codeIsBoundToUser() {
        String a = newEmail();
        String b = newEmail();
        register(a, PASSWORD);
        register(b, PASSWORD);
        String codeA = awaitCode(a);
        String codeB = awaitCode(b);

        if (!codeA.equals(codeB)) {                                   // trùng 1/1.000.000 thì bỏ qua phép thử chéo
            assertThat(verifyEmail(b, codeA, "D").status()).isEqualTo(400);
        }
        assertThat(verifyEmail(b, codeB, "D").status()).as("mã đúng của B vẫn dùng được").isEqualTo(200);
        assertThat(verifyEmail(a, codeA, "D").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Mã xác nhận email không dùng được ở bước quên mật khẩu")
    void verifyCodeCannotBeUsedForPasswordReset() {
        String email = newEmail();
        register(email, PASSWORD);
        String code = awaitCode(email);

        var r = api.post("/api/auth/verify-reset-code", Json.of("email", email, "code", code));

        assertThat(r.status()).isEqualTo(400);
        assertThat(r.has("$.resetToken")).isFalse();
    }

    @Test
    @DisplayName("Mã quên mật khẩu không dùng được để xác nhận email của tài khoản chưa xác nhận khác")
    void resetCodeCannotVerifyEmail() {
        var verified = newVerifiedAccount();
        int before = mail.count(verified.email());
        api.post("/api/auth/forgot-password", Json.of("email", verified.email()));
        String resetCode = awaitCode(verified.email(), before);
        String pending = newEmail();
        register(pending, PASSWORD);

        assertThat(verifyEmail(pending, resetCode, "D").status()).isEqualTo(400);
        assertThat(verifyEmail(verified.email(), resetCode, "D").status())
                .as("tài khoản đã xác nhận không dùng verify-email").isEqualTo(400);
    }

    @Test
    @DisplayName("Email chứa mã nhưng KHÔNG chứa mật khẩu hay bản băm")
    void mailDoesNotLeakSecrets() {
        String email = newEmail();
        register(email, PASSWORD);
        awaitCode(email);

        var body = mail.to(email).get(0).body();
        assertThat(body).doesNotContain(PASSWORD).doesNotContain("$2");
    }

    @Test
    @DisplayName("Phản hồi đăng nhập/đăng ký không bao giờ chứa mã xác nhận hay bản băm")
    void responsesDoNotLeakCode() {
        String email = newEmail();
        var reg = register(email, PASSWORD);
        String code = awaitCode(email);

        assertThat(reg.body()).doesNotContain(code).doesNotContainIgnoringCase("hash");
        var wrong = verifyEmail(email, wrongCodeFor(code), "D");
        assertThat(wrong.body()).doesNotContain(code).doesNotContainIgnoringCase("hash");
    }
}

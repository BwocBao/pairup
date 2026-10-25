package com.pairup.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.IntegrationTest;
import com.pairup.support.Json;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Việc gửi email (CodeMailListener): chỉ gửi SAU KHI mã đã lưu, nội dung đúng, và SMTP chết không làm hỏng đăng ký.
 * Chỗ này dùng CapturingEmailSender thay cho SMTP thật; đường gửi SMTP thật chưa được test tự động.
 */
class MailDeliveryTest extends IntegrationTest {

    @Test
    @DisplayName("Email xác nhận: gửi tới địa chỉ đã chuẩn hóa, tiêu đề + nội dung tiếng Việt, mã và thời hạn 10 phút")
    void verificationMailContent() {
        String email = newEmail();
        register(email.toUpperCase(), PASSWORD);
        String code = awaitCode(email);

        var m = mail.to(email).get(0);
        assertThat(m.subject()).isEqualTo("Mã xác nhận email PairUp");
        assertThat(m.body()).contains(code, "10 phút", "Mã xác nhận email của bạn là").contains("PairUp");
    }

    @Test
    @DisplayName("Email quên mật khẩu có tiêu đề riêng, khác email xác nhận")
    void resetMailContent() {
        var acc = newVerifiedAccount();
        int before = mail.count(acc.email());
        api.post("/api/auth/forgot-password", Json.of("email", acc.email()));
        String code = awaitCode(acc.email(), before);

        var m = mail.to(acc.email()).get(before);
        assertThat(m.subject()).isEqualTo("Mã đặt lại mật khẩu PairUp");
        assertThat(m.body()).contains(code, "Mã đặt lại mật khẩu của bạn là");
    }

    @Test
    @DisplayName("SMTP chết: đăng ký VẪN thành công và nhanh, mã vẫn được lưu; SMTP chạy lại thì 'gửi lại mã' dùng được")
    void smtpFailureDoesNotBreakRegistration() {
        String email = newEmail();
        mail.setFailing(true);

        long start = System.nanoTime();
        var reg = register(email, PASSWORD);
        Duration took = Duration.ofNanos(System.nanoTime() - start);
        awaitMailIdle();

        assertThat(reg.status()).isEqualTo(201);
        assertThat(took).as("API không chờ việc gửi email").isLessThan(Duration.ofSeconds(5));
        assertThat(mail.total()).as("chưa email nào gửi được").isZero();
        assertThat(jdbc.queryForObject("select count(*) from email_code", Integer.class)).isEqualTo(1);

        mail.setFailing(false);
        skipCodeCooldown();
        assertThat(api.post("/api/auth/resend-verification", Json.of("email", email)).status()).isEqualTo(204);
        assertThat(verifyEmail(email, awaitCode(email), "D").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("SMTP chết: quên mật khẩu vẫn trả 204 (không lộ thông tin, không lỗi 500)")
    void smtpFailureOnForgotPassword() {
        var acc = newVerifiedAccount();
        mail.setFailing(true);

        var r = api.post("/api/auth/forgot-password", Json.of("email", acc.email()));
        awaitMailIdle();

        assertThat(r.status()).isEqualTo(204);
    }

    @Test
    @DisplayName("Đăng ký bị từ chối (dữ liệu sai, trùng email): không gửi email nào")
    void noMailWhenRegistrationFails() {
        var acc = newVerifiedAccount();
        int before = mail.total();

        register(acc.email(), PASSWORD);                                            // 409
        api.post("/api/auth/register", Json.of("email", newEmail(), "password", "abc",
                "displayName", "X", "level", "B1"));                                // 400
        awaitMailIdle();

        assertThat(mail.total()).isEqualTo(before);
    }
}

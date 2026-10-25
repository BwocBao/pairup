package com.pairup.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.auth.service.AccountCleanupJob;
import com.pairup.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Việc dọn định kỳ: xóa tài khoản chưa xác nhận quá 24 giờ và mã email hết hạn quá 1 ngày. Gọi tay, không chờ lịch. */
class AccountCleanupTest extends IntegrationTest {

    @Autowired AccountCleanupJob job;

    private long insertUser(String email, boolean verified, String createdAgo) {
        return jdbc.queryForObject("insert into users(email, password_hash, display_name, level, email_verified, created_at)"
                + " values (?, 'x', 'Cu', 'B1', ?, now() - cast(? as interval)) returning id",
                Long.class, email, verified, createdAgo);
    }

    @Test
    @DisplayName("Xóa tài khoản chưa xác nhận quá 24 giờ, kèm mọi dữ liệu con (CASCADE); giữ phần còn lại")
    void removesOnlyStaleUnverifiedAccounts() {
        long stale = insertUser("stale@test.com", false, "25 hours");
        insertUser("fresh@test.com", false, "1 hour");
        insertUser("oldverified@test.com", true, "30 days");
        jdbc.update("insert into email_code(user_id, purpose, code_hash, expires_at)"
                + " values (?, 'VERIFY_EMAIL', repeat('a', 64), now() + interval '5 minutes')", stale);
        jdbc.update("insert into refresh_token(user_id, token_hash, family_id, expires_at)"
                + " values (?, repeat('b', 64), gen_random_uuid(), now() + interval '1 day')", stale);
        jdbc.update("insert into user_preference(user_id) values (?)", stale);

        job.cleanup();

        assertThat(countUsers("stale@test.com")).isZero();
        assertThat(countUsers("fresh@test.com")).as("chưa quá 24 giờ").isEqualTo(1);
        assertThat(countUsers("oldverified@test.com")).as("đã xác nhận thì không bao giờ bị dọn").isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from email_code", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from refresh_token", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from user_preference", Integer.class)).isZero();
    }

    @Test
    @DisplayName("Xóa mã email hết hạn quá 1 ngày; giữ mã mới hết hạn")
    void removesOldExpiredCodes() {
        long verified = insertUser("v@test.com", true, "30 days");
        jdbc.update("insert into email_code(user_id, purpose, code_hash, expires_at)"
                + " values (?, 'RESET_PASSWORD', repeat('1', 64), now() - interval '2 days')", verified);
        jdbc.update("insert into email_code(user_id, purpose, code_hash, expires_at)"
                + " values (?, 'RESET_PASSWORD', repeat('2', 64), now() - interval '1 hour')", verified);
        jdbc.update("insert into email_code(user_id, purpose, code_hash, expires_at)"
                + " values (?, 'RESET_PASSWORD', repeat('3', 64), now() + interval '5 minutes')", verified);

        job.cleanup();

        var left = jdbc.queryForList("select code_hash from email_code order by code_hash", String.class);
        assertThat(left).containsExactly("2".repeat(64), "3".repeat(64));
    }

    @Test
    @DisplayName("Email của tài khoản bị dọn được đăng ký lại bình thường")
    void emailIsFreedAfterCleanup() {
        insertUser("again@test.com", false, "25 hours");
        assertThat(register("again@test.com", PASSWORD).status())
                .as("đang chờ xác nhận thì đăng ký lại ghi đè").isEqualTo(201);
        jdbc.update("update users set created_at = now() - interval '25 hours' where email = 'again@test.com'");
        skipCodeCooldown();

        job.cleanup();
        assertThat(countUsers("again@test.com")).isZero();
        assertThat(register("again@test.com", PASSWORD).status()).isEqualTo(201);
        assertThat(countUsers("again@test.com")).isEqualTo(1);
    }

    @Test
    @DisplayName("Chạy khi không có gì để dọn: không lỗi")
    void nothingToClean() {
        job.cleanup();
        job.cleanup();
    }
}

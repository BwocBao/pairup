package com.pairup.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.Api;
import com.pairup.support.IntegrationTest;
import com.pairup.support.Json;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import java.util.stream.Stream;

/** POST /api/auth/register: tạo tài khoản CHƯA xác nhận, gửi mã, kiểm tra dữ liệu, trùng email, tranh chấp đồng thời. */
class RegistrationTest extends IntegrationTest {

    @Test
    @DisplayName("Đăng ký hợp lệ: 201, chưa có token, email được chuẩn hóa, mã hết hạn/gửi lại đúng cấu hình")
    void registerCreatesUnverifiedAccount() {
        String email = newEmail();
        var r = api.post("/api/auth/register", Json.of(
                "email", email.toUpperCase(), "password", PASSWORD, "displayName", "  Nguyễn Văn Á  ",
                "level", "B1", "goals", List.of("TRAVEL", "WORK"), "dailyGoalMinutes", 15));

        assertThat(r.status()).isEqualTo(201);
        assertThat(r.<String>at("$.email")).isEqualTo(email);                    // chữ thường
        assertThat(r.<Boolean>at("$.verificationRequired")).isTrue();
        assertThat(r.<Integer>at("$.codeExpiresInSeconds")).isEqualTo(600);
        assertThat(r.<Integer>at("$.resendAfterSeconds")).isEqualTo(60);
        assertThat(r.has("$.accessToken")).as("đăng ký chưa được cấp token").isFalse();
        assertThat(r.has("$.refreshToken")).isFalse();

        var row = jdbc.queryForMap("select * from users where email = ?", email);
        assertThat(row.get("email_verified")).isEqualTo(false);
        assertThat(row.get("display_name")).isEqualTo("Nguyễn Văn Á");           // đã cắt khoảng trắng, giữ dấu
        assertThat(row.get("level")).isEqualTo("B1");
        assertThat(row.get("daily_goal_minutes")).isEqualTo(15);
        assertThat(row.get("role")).isEqualTo("USER");
        assertThat(row.get("status")).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("Mật khẩu được băm BCrypt, không lưu mật khẩu gốc")
    void passwordIsHashed() {
        String email = newEmail();
        register(email, PASSWORD);

        String hash = jdbc.queryForObject("select password_hash from users where email = ?", String.class, email);
        assertThat(hash).startsWith("$2").isNotEqualTo(PASSWORD).doesNotContain(PASSWORD);
    }

    @Test
    @DisplayName("Đăng ký gửi đúng một email tới địa chỉ đã chuẩn hóa, chứa mã 6 số")
    void registerSendsOneEmailWithCode() {
        String email = newEmail();
        register(email, PASSWORD);

        String code = awaitCode(email);
        awaitMailIdle();
        assertThat(mail.count(email)).isEqualTo(1);
        assertThat(code).matches("\\d{6}");
        assertThat(mail.to(email).get(0).subject()).contains("xác nhận");
    }

    @Test
    @DisplayName("Email đã thuộc tài khoản đã xác nhận: 409 EMAIL_TAKEN, kể cả khác chữ hoa/thường")
    void duplicateVerifiedEmailRejected() {
        var acc = newVerifiedAccount();

        var same = register(acc.email(), PASSWORD);
        assertThat(same.status()).isEqualTo(409);
        assertThat(same.code()).isEqualTo("EMAIL_TAKEN");

        var upper = register(acc.email().toUpperCase(), PASSWORD);
        assertThat(upper.status()).isEqualTo(409);
        assertThat(countUsers(acc.email())).isEqualTo(1);
    }

    static Stream<Arguments> invalidBodies() {
        String ok = "Abcd1234";
        return Stream.of(
                Arguments.of("mật khẩu quá ngắn", Json.of("email", "a1@test.com", "password", "abc", "displayName", "X", "level", "B1")),
                Arguments.of("mật khẩu thiếu chữ hoa", Json.of("email", "a2@test.com", "password", "abcd1234", "displayName", "X", "level", "B1")),
                Arguments.of("mật khẩu thiếu chữ số", Json.of("email", "a3@test.com", "password", "Abcdefgh", "displayName", "X", "level", "B1")),
                Arguments.of("mật khẩu dài hơn 72 ký tự", Json.of("email", "a4@test.com", "password", "Aa1" + "x".repeat(70), "displayName", "X", "level", "B1")),
                Arguments.of("email sai dạng", Json.of("email", "khong-phai-email", "password", ok, "displayName", "X", "level", "B1")),
                Arguments.of("thiếu email", Json.of("password", ok, "displayName", "X", "level", "B1")),
                Arguments.of("tên hiển thị rỗng", Json.of("email", "a5@test.com", "password", ok, "displayName", "   ", "level", "B1")),
                Arguments.of("tên hiển thị quá 50 ký tự", Json.of("email", "a6@test.com", "password", ok, "displayName", "a".repeat(51), "level", "B1")),
                Arguments.of("trình độ B2 (chỉ nhận A1, B1, C1)", Json.of("email", "a7@test.com", "password", ok, "displayName", "X", "level", "B2")),
                Arguments.of("thiếu trình độ", Json.of("email", "a8@test.com", "password", ok, "displayName", "X")),
                Arguments.of("mục tiêu là null", Json.of("email", "a9@test.com", "password", ok, "displayName", "X", "level", "B1", "goals", Json.raw("[null]"))),
                Arguments.of("mục tiêu không có trong danh sách", Json.of("email", "b1@test.com", "password", ok, "displayName", "X", "level", "B1", "goals", List.of("HACK"))),
                Arguments.of("số phút mỗi ngày = 7", Json.of("email", "b2@test.com", "password", ok, "displayName", "X", "level", "B1", "dailyGoalMinutes", 7)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidBodies")
    @DisplayName("Dữ liệu sai: 400 VALIDATION_ERROR và không tạo tài khoản")
    void invalidInputRejected(String name, String body) {
        var r = api.post("/api/auth/register", body);

        assertThat(r.status()).isEqualTo(400);
        assertThat(r.code()).isEqualTo("VALIDATION_ERROR");
        assertThat(jdbc.queryForObject("select count(*) from users", Integer.class)).isZero();
        assertThat(mail.total()).isZero();
    }

    @Test
    @DisplayName("JSON hỏng hoặc thân rỗng: 400, không phải 500")
    void malformedBody() {
        assertThat(api.post("/api/auth/register", "{khong phai json").status()).isEqualTo(400);
        assertThat(api.post("/api/auth/register", "").status()).isEqualTo(400);
        assertThat(api.post("/api/auth/register", "[]").status()).isEqualTo(400);
    }

    @Test
    @DisplayName("Nhiều người đăng ký CÙNG LÚC cùng một email: đúng 1 tài khoản, đúng 1 mã, không lỗi 500")
    void concurrentRegisterSameEmail() throws Exception {
        String email = newEmail();
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Callable<Api.Resp>> jobs = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                jobs.add(() -> register(email, PASSWORD));
            }
            List<Integer> statuses = new ArrayList<>();
            for (Future<Api.Resp> f : pool.invokeAll(jobs)) {
                statuses.add(f.get().status());
            }

            assertThat(statuses).as("trạng thái các yêu cầu: %s", statuses)
                    .allMatch(s -> s == 201 || s == 409 || s == 429);
            assertThat(statuses.stream().filter(s -> s == 201).count()).isEqualTo(1);
            assertThat(countUsers(email)).isEqualTo(1);
            awaitMailIdle();
            assertThat(mail.count(email)).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from email_code", Integer.class)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }
}

package com.pairup;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.IntegrationTest;
import com.pairup.support.Json;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Xử lý lỗi chung (GlobalExceptionHandler + Spring Security): mã trạng thái đúng, JSON thống nhất, không lộ nội bộ. */
class ErrorHandlingTest extends IntegrationTest {

    @Test
    @DisplayName("Lỗi dữ liệu có 'details' chỉ rõ trường nào sai")
    void validationDetails() {
        var r = api.post("/api/auth/register", Json.of("email", "khong-hop-le", "password", "abc",
                "displayName", "X", "level", "B2"));

        assertThat(r.status()).isEqualTo(400);
        assertThat(r.code()).isEqualTo("VALIDATION_ERROR");
        assertThat(r.has("$.details.email")).isTrue();
        assertThat(r.has("$.details.password")).isTrue();
        assertThat(r.has("$.details.level")).isTrue();
        assertThat(r.has("$.details.displayName")).as("trường đúng không bị báo").isFalse();
    }

    @Test
    @DisplayName("Sai phương thức HTTP: 405; sai kiểu nội dung: 415 (không phải 500)")
    void httpLevelErrors() {
        var acc = newVerifiedAccount();
        // Chỉ POST được mở công khai; GET vào đường đăng nhập khi chưa đăng nhập là 401, khi đã đăng nhập mới tới được 405
        assertThat(api.get("/api/auth/login").status()).isEqualTo(401);
        assertThat(api.get("/api/auth/login", acc.accessToken()).status()).isEqualTo(405);
        var textBody = api.send("POST", "/api/auth/login", "email=a", null, Map.of("Content-Type", "text/plain"));
        assertThat(textBody.status()).isEqualTo(415);
    }

    @Test
    @DisplayName("Đường dẫn không tồn tại: chưa đăng nhập thì 401, đã đăng nhập thì 404")
    void unknownPath() {
        var acc = newVerifiedAccount();

        assertThat(api.get("/api/khong-co").status()).isEqualTo(401);
        assertThat(api.get("/api/khong-co", acc.accessToken()).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("Nội dung lỗi không lộ stack trace hay tên lớp nội bộ")
    void noInternalDetailsInErrors() {
        var acc = newVerifiedAccount();
        var bodies = new String[] {
                api.post("/api/auth/register", "{hong").body(),
                api.post("/api/auth/login", "{}").body(),
                api.delete("/api/users/me/sessions/abc", acc.accessToken()).body(),
                loginRaw("khong@test.com", "Abcd1234", "D").body(),
                api.get("/api/khong-co", acc.accessToken()).body()};

        for (String b : bodies) {
            assertThat(b).doesNotContain("Exception", "at com.", "org.springframework", "java.lang", "SQL");
        }
    }

    @Test
    @DisplayName("Mọi lỗi nghiệp vụ có đúng dạng {code, message}")
    void errorShape() {
        var r = loginRaw("khong@test.com", "Abcd1234", "D");

        assertThat(r.has("$.code")).isTrue();
        assertThat(r.has("$.message")).isTrue();
        assertThat(r.<String>at("$.message")).isNotBlank();
    }
}

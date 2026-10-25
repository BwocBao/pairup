package com.pairup.user;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.IntegrationTest;
import com.pairup.support.Json;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** GET / PUT /api/users/me: xem và sửa hồ sơ. Trình độ KHÔNG sửa được qua đây (hệ thống tự nâng sau). */
class ProfileTest extends IntegrationTest {

    @Test
    @DisplayName("Xem hồ sơ: đúng dữ liệu lúc đăng ký, không lộ mật khẩu")
    void getProfile() {
        var acc = newVerifiedAccount();

        var r = me(acc.accessToken());

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.email")).isEqualTo(acc.email());
        assertThat(r.<String>at("$.displayName")).isEqualTo("Ten Test");
        assertThat(r.<String>at("$.level")).isEqualTo("B1");
        assertThat(r.<List<String>>at("$.goals")).containsExactly("TRAVEL");
        assertThat(r.<Integer>at("$.dailyGoalMinutes")).isEqualTo(10);
        assertThat(r.body()).doesNotContainIgnoringCase("password");
    }

    @Test
    @DisplayName("Sửa tên, mục tiêu, số phút: lưu thật, tên được cắt khoảng trắng")
    void updateProfile() {
        var acc = newVerifiedAccount();

        var r = api.put("/api/users/me", Json.of("displayName", "  Tên Mới  ", "goals", List.of("WORK", "FUN"),
                "dailyGoalMinutes", 30), acc.accessToken());

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.displayName")).isEqualTo("Tên Mới");
        assertThat(r.<List<String>>at("$.goals")).containsExactly("WORK", "FUN");
        assertThat(r.<Integer>at("$.dailyGoalMinutes")).isEqualTo(30);

        var again = me(acc.accessToken());
        assertThat(again.<String>at("$.displayName")).isEqualTo("Tên Mới");
        assertThat(again.<List<String>>at("$.goals")).containsExactly("WORK", "FUN");
    }

    @Test
    @DisplayName("Sửa từng phần: chỉ gửi trường nào thì đổi trường đó")
    void partialUpdate() {
        var acc = newVerifiedAccount();
        api.put("/api/users/me", Json.of("displayName", "Giu Nguyen"), acc.accessToken());

        var r = api.put("/api/users/me", Json.of("dailyGoalMinutes", 5), acc.accessToken());

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<Integer>at("$.dailyGoalMinutes")).isEqualTo(5);
        assertThat(r.<String>at("$.displayName")).isEqualTo("Giu Nguyen");
        assertThat(r.<List<String>>at("$.goals")).containsExactly("TRAVEL");
    }

    @Test
    @DisplayName("Gửi level để tự nâng trình độ: bị bỏ qua, trình độ không đổi")
    void levelCannotBeChanged() {
        var acc = newVerifiedAccount();

        var r = api.put("/api/users/me", Json.of("level", "C1", "displayName", "X1"), acc.accessToken());

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.level")).isEqualTo("B1");
        assertThat(jdbc.queryForObject("select level from users where email = ?", String.class, acc.email()))
                .isEqualTo("B1");
    }

    @Test
    @DisplayName("Không thể sửa email, vai trò hay trạng thái bằng cách gửi thêm trường")
    void cannotMassAssignSensitiveFields() {
        var acc = newVerifiedAccount();

        api.put("/api/users/me", Json.of("email", "hack@test.com", "role", "ADMIN", "status", "ACTIVE",
                "emailVerified", false, "displayName", "Ten"), acc.accessToken());

        var row = jdbc.queryForMap("select email, role, email_verified from users where id = ?", userId(acc.email()));
        assertThat(row.get("email")).isEqualTo(acc.email());
        assertThat(row.get("role")).isEqualTo("USER");
        assertThat(row.get("email_verified")).isEqualTo(true);
    }

    @Test
    @DisplayName("Dữ liệu sai: 400 và không đổi gì")
    void invalidUpdates() {
        var acc = newVerifiedAccount();
        String t = acc.accessToken();

        assertThat(api.put("/api/users/me", Json.of("goals", List.of("HACK")), t).status()).isEqualTo(400);
        assertThat(api.put("/api/users/me", Json.of("dailyGoalMinutes", 7), t).status()).isEqualTo(400);
        assertThat(api.put("/api/users/me", Json.of("displayName", "   "), t).status()).isEqualTo(400);
        assertThat(api.put("/api/users/me", Json.of("displayName", "a".repeat(51)), t).status()).isEqualTo(400);
        assertThat(api.put("/api/users/me", Json.of("displayName", ""), t).status()).isEqualTo(400);
        assertThat(api.put("/api/users/me", "khong phai json", t).status()).isEqualTo(400);

        assertThat(me(t).<String>at("$.displayName")).isEqualTo("Ten Test");
    }

    @Test
    @DisplayName("Người này sửa hồ sơ không ảnh hưởng người kia")
    void profilesAreIsolated() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();

        api.put("/api/users/me", Json.of("displayName", "Chi A"), a.accessToken());

        assertThat(me(b.accessToken()).<String>at("$.displayName")).isEqualTo("Ten Test");
    }
}

package com.pairup.progress;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.Api;
import com.pairup.support.IntegrationTest;
import com.pairup.support.Json;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Hành trình trình độ: GET /api/users/me/level-history, và việc ghi bước INITIAL lúc đăng ký. */
class LevelHistoryTest extends IntegrationTest {

    private Api.Resp history(Account a) {
        return api.get("/api/users/me/level-history", a.accessToken());
    }

    private int rows(String email) {
        return jdbc.queryForObject("select count(*) from level_history where user_id = (select id from users where email = ?)", Integer.class, email);
    }

    private Api.Resp registerWithLevel(String email, String level) {
        return api.post("/api/auth/register", Json.of("email", email, "password", PASSWORD, "displayName", "Ten Test",
                "level", level, "goals", List.of("TRAVEL"), "dailyGoalMinutes", 10));
    }

    @Test
    @DisplayName("Đăng ký ghi đúng một bước INITIAL mang trình độ khởi đầu; GET trả trình độ hiện tại và bước đó")
    void registerRecordsInitialStep() {
        var a = newVerifiedAccount();           // đăng ký với trình độ B1

        var r = history(a);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.currentLevel")).isEqualTo("B1");
        assertThat(r.<List<Object>>at("$.entries")).hasSize(1);
        assertThat(r.<String>at("$.entries[0].toLevel")).isEqualTo("B1");
        assertThat(r.<String>at("$.entries[0].reason")).isEqualTo("INITIAL");
        assertThat(r.<Object>at("$.entries[0].fromLevel")).isNull();
        assertThat(r.<String>at("$.entries[0].createdAt")).isNotBlank();
        assertThat(rows(a.email())).isEqualTo(1);
    }

    @Test
    @DisplayName("Đăng ký lại bằng email của tài khoản CHƯA xác nhận (chọn trình độ khác) vẫn chỉ có một bước, theo trình độ mới")
    void reRegisterOverwritesInitialStep() {
        String email = newEmail();
        assertThat(registerWithLevel(email, "A1").status()).isEqualTo(201);
        skipCodeCooldown();

        assertThat(registerWithLevel(email, "C1").status()).isEqualTo(201);

        assertThat(rows(email)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select to_level from level_history where user_id = (select id from users where email = ?)", String.class, email))
                .isEqualTo("C1");
    }

    @Test
    @DisplayName("Mốc đổi trình độ lúc đăng ký bằng ngày tạo tài khoản")
    void changedAtStartsAtCreation() {
        var a = newVerifiedAccount();

        var r = history(a);

        assertThat(r.<String>at("$.changedAt")).isEqualTo(r.<String>at("$.entries[0].createdAt"));
    }

    @Test
    @DisplayName("Sau khi được nâng: các bước cũ nhất trước (B1 rồi B1 sang B2), trình độ hiện tại và mốc lấy từ hồ sơ")
    void entriesAreOldestFirst() {
        var a = newVerifiedAccount();
        jdbc.update("update users set level = 'B2', level_changed_at = now() where email = ?", a.email());
        jdbc.update("insert into level_history (user_id, from_level, to_level, reason, created_at) values (?, 'B1', 'B2', 'AUTO', now())", userId(a.email()));

        var r = history(a);

        assertThat(r.<String>at("$.currentLevel")).isEqualTo("B2");
        assertThat(r.<List<String>>at("$.entries[*].toLevel")).containsExactly("B1", "B2");
        assertThat(r.<List<String>>at("$.entries[*].reason")).containsExactly("INITIAL", "AUTO");
        assertThat(r.<String>at("$.entries[1].fromLevel")).isEqualTo("B1");
    }

    @Test
    @DisplayName("Tài khoản không có dòng nào (tạo ngoài luồng đăng ký): trả một bước INITIAL tạm theo trình độ hiện tại, không ghi gì xuống CSDL")
    void synthesizedWhenMissing() {
        var a = newVerifiedAccount();
        jdbc.update("delete from level_history where user_id = ?", userId(a.email()));

        var r = history(a);

        assertThat(r.<List<Object>>at("$.entries")).hasSize(1);
        assertThat(r.<String>at("$.entries[0].toLevel")).isEqualTo("B1");
        assertThat(r.<String>at("$.entries[0].reason")).isEqualTo("INITIAL");
        assertThat(rows(a.email())).isZero();
    }

    @Test
    @DisplayName("Mỗi người chỉ thấy hành trình của mình; chưa đăng nhập thì 401")
    void authenticationAndIsolation() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        jdbc.update("update users set level = 'C1' where email = ?", b.email());

        assertThat(history(a).<String>at("$.currentLevel")).isEqualTo("B1");
        assertThat(history(b).<String>at("$.currentLevel")).isEqualTo("C1");
        assertThat(api.get("/api/users/me/level-history").status()).isEqualTo(401);
    }
}

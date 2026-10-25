package com.pairup.user;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.Api;
import com.pairup.support.IntegrationTest;
import com.pairup.support.Json;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** PUT /api/users/me/password: đổi mật khẩu khi đang đăng nhập; mọi phiên cũ bị đăng xuất, thiết bị này nhận phiên mới. */
class ChangePasswordTest extends IntegrationTest {

    private Api.Resp change(String token, String current, String next) {
        return api.put("/api/users/me/password",
                Json.of("currentPassword", current, "newPassword", next, "deviceName", "May Moi"), token);
    }

    @Test
    @DisplayName("Đổi thành công: nhận phiên mới; mọi token cũ (mọi thiết bị) chết; mật khẩu cũ không còn đăng nhập được")
    void changeSucceeds() {
        var acc = newVerifiedAccount();
        var a1 = login(acc, "A1");
        var a2 = login(acc, "A2");

        var r = change(a1.accessToken(), PASSWORD, NEW_PASSWORD);

        assertThat(r.status()).isEqualTo(200);
        String newAccess = r.at("$.accessToken");
        String newRefresh = r.at("$.refreshToken");
        assertThat(me(a1.accessToken()).status()).as("token cũ của thiết bị đang đổi").isEqualTo(401);
        assertThat(me(a2.accessToken()).status()).as("token của thiết bị khác").isEqualTo(401);
        assertThat(refresh(a1.refreshToken()).status()).isEqualTo(401);
        assertThat(refresh(a2.refreshToken()).status()).isEqualTo(401);
        assertThat(me(newAccess).status()).as("phiên mới dùng được").isEqualTo(200);
        assertThat(refresh(newRefresh).status()).isEqualTo(200);
        assertThat(loginRaw(acc.email(), PASSWORD, "D").status()).isEqualTo(401);
        assertThat(loginRaw(acc.email(), NEW_PASSWORD, "D").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Sai mật khẩu hiện tại: 400 INVALID_CURRENT_PASSWORD và không đổi gì")
    void wrongCurrentPassword() {
        var acc = newVerifiedAccount();

        var r = change(acc.accessToken(), "Sai12345", NEW_PASSWORD);

        assertThat(r.status()).isEqualTo(400);
        assertThat(r.code()).isEqualTo("INVALID_CURRENT_PASSWORD");
        assertThat(me(acc.accessToken()).status()).as("không bị đăng xuất").isEqualTo(200);
        assertThat(loginRaw(acc.email(), PASSWORD, "D").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Mật khẩu mới trùng mật khẩu cũ hoặc quá yếu: 400")
    void invalidNewPassword() {
        var acc = newVerifiedAccount();

        assertThat(change(acc.accessToken(), PASSWORD, PASSWORD).status()).isEqualTo(400);
        assertThat(change(acc.accessToken(), PASSWORD, "abc").status()).isEqualTo(400);
        assertThat(change(acc.accessToken(), PASSWORD, "alllowercase1").status()).isEqualTo(400);
        assertThat(me(acc.accessToken()).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Giới hạn: tối đa 5 lần đoán mật khẩu hiện tại mỗi 15 phút; lần 6 bị 429 kể cả khi nhập ĐÚNG")
    void guessLimit() {
        var acc = newVerifiedAccount();

        List<Integer> results = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            results.add(change(acc.accessToken(), "Sai12345", NEW_PASSWORD).status());
        }

        assertThat(results).containsExactly(400, 400, 400, 400, 400, 429, 429);
        assertThat(change(acc.accessToken(), PASSWORD, NEW_PASSWORD).status()).isEqualTo(429);
    }

    @Test
    @DisplayName("Bộ đếm đoán mật khẩu tính theo từng người, người khác đổi bình thường")
    void limitIsPerUser() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        for (int i = 0; i < 6; i++) {
            change(a.accessToken(), "Sai12345", NEW_PASSWORD);
        }

        assertThat(change(b.accessToken(), PASSWORD, NEW_PASSWORD).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Mật khẩu mới được băm BCrypt và thay thế bản cũ")
    void newPasswordIsHashed() {
        var acc = newVerifiedAccount();
        String before = jdbc.queryForObject("select password_hash from users where email = ?", String.class, acc.email());

        change(acc.accessToken(), PASSWORD, NEW_PASSWORD);

        String after = jdbc.queryForObject("select password_hash from users where email = ?", String.class, acc.email());
        assertThat(after).startsWith("$2").isNotEqualTo(before).doesNotContain(NEW_PASSWORD);
    }
}

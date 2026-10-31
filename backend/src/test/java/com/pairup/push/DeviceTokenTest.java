package com.pairup.push;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.IntegrationTest;
import com.pairup.support.Json;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Đăng ký và xóa mã thiết bị FCM: POST /api/notifications/register-token và unregister-token. */
class DeviceTokenTest extends IntegrationTest {

    private com.pairup.support.Api.Resp register(Account who, String token) {
        return api.post("/api/notifications/register-token", Json.of("fcmToken", token), who.accessToken());
    }

    private com.pairup.support.Api.Resp unregister(Account who, String token) {
        return api.post("/api/notifications/unregister-token", Json.of("fcmToken", token), who.accessToken());
    }

    private List<String> tokensOf(Account who) {
        return jdbc.queryForList("select fcm_token from device_token where user_id = ? order by id", String.class, userId(who.email()));
    }

    @Test
    @DisplayName("Đăng ký mã thiết bị: 204 và có một dòng cho người đang đăng nhập; đăng ký lặp lại vô hại")
    void registerStoresToken() {
        var a = newVerifiedAccount();

        assertThat(register(a, "fcm-token-1").status()).isEqualTo(204);
        assertThat(register(a, "fcm-token-1").status()).isEqualTo(204);

        assertThat(tokensOf(a)).containsExactly("fcm-token-1");
        assertThat(jdbc.queryForObject("select platform from device_token", String.class)).isEqualTo("ANDROID");
    }

    @Test
    @DisplayName("Một người nhiều máy: mỗi máy một dòng")
    void manyDevicesPerUser() {
        var a = newVerifiedAccount();

        register(a, "phone");
        register(a, "tablet");

        assertThat(tokensOf(a)).containsExactly("phone", "tablet");
    }

    @Test
    @DisplayName("Đổi tài khoản trên cùng một máy: mã chuyển sang người mới, người cũ không còn nhận thông báo trên máy đó")
    void tokenMovesToNewAccount() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        register(a, "shared-phone");

        register(b, "shared-phone");

        assertThat(tokensOf(a)).isEmpty();
        assertThat(tokensOf(b)).containsExactly("shared-phone");
        assertThat(jdbc.queryForObject("select count(*) from device_token", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("Xóa mã (đăng xuất): xóa đúng mã của mình; mã của người khác hoặc không tồn tại thì không làm gì và vẫn 204")
    void unregisterOnlyOwnToken() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        register(a, "a-phone");
        register(b, "b-phone");

        assertThat(unregister(a, "b-phone").status()).isEqualTo(204);
        assertThat(tokensOf(b)).containsExactly("b-phone");
        assertThat(unregister(a, "khong-co").status()).isEqualTo(204);

        assertThat(unregister(a, "a-phone").status()).isEqualTo(204);
        assertThat(tokensOf(a)).isEmpty();
        assertThat(unregister(a, "a-phone").status()).isEqualTo(204);
    }

    @Test
    @DisplayName("Mỗi người chỉ giữ 10 mã mới nhất: máy cũ bỏ không dùng bị dọn dần")
    void keepsOnlyNewestTokens() {
        var a = newVerifiedAccount();

        for (int i = 1; i <= 12; i++) {
            register(a, "device-" + i);
        }

        List<String> kept = tokensOf(a);
        assertThat(kept).hasSize(10);
        assertThat(kept).doesNotContain("device-1", "device-2").contains("device-3", "device-12");
    }

    @Test
    @DisplayName("Mã trống hoặc dài quá 255 ký tự: 400 VALIDATION_ERROR; chưa đăng nhập: 401")
    void validation() {
        var a = newVerifiedAccount();

        assertThat(register(a, "").status()).isEqualTo(400);
        assertThat(register(a, "   ").status()).isEqualTo(400);
        assertThat(register(a, "x".repeat(256)).code()).isEqualTo("VALIDATION_ERROR");
        assertThat(register(a, "x".repeat(255)).status()).isEqualTo(204);
        assertThat(api.post("/api/notifications/register-token", Json.of("fcmToken", "t")).status()).isEqualTo(401);
        assertThat(api.post("/api/notifications/unregister-token", Json.of("fcmToken", "t")).status()).isEqualTo(401);
        assertThat(api.post("/api/notifications/register-token", "{}", a.accessToken()).status()).isEqualTo(400);
    }

    @Test
    @DisplayName("Xóa tài khoản người dùng thì mã thiết bị của họ cũng mất theo (CASCADE)")
    void tokensDieWithUser() {
        var a = newVerifiedAccount();
        register(a, "gone-with-user");

        jdbc.update("delete from users where email = ?", a.email());

        assertThat(jdbc.queryForObject("select count(*) from device_token", Integer.class)).isZero();
    }
}

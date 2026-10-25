package com.pairup.user;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.IntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** GET /api/users/me/sessions và DELETE /api/users/me/sessions/{familyId}: xem và đăng xuất từng thiết bị. */
class SessionsTest extends IntegrationTest {

    private List<Map<String, Object>> sessions(String token) {
        var r = api.get("/api/users/me/sessions", token);
        assertThat(r.status()).isEqualTo(200);
        return r.at("$");
    }

    private UUID familyOf(List<Map<String, Object>> list, String deviceName) {
        return list.stream().filter(s -> deviceName.equals(s.get("deviceName")))
                .map(s -> UUID.fromString((String) s.get("familyId"))).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("Liệt kê thiết bị: mỗi họ một dòng, đúng một dòng là thiết bị đang dùng")
    void listSessions() {
        var acc = newVerifiedAccount();                       // phiên mở lúc xác nhận email = 1 thiết bị
        var phone = login(acc, "Phone");
        login(acc, "Laptop");
        login(acc, "Tablet");

        var list = sessions(phone.accessToken());

        assertThat(list).hasSize(4);
        assertThat(list).extracting(s -> s.get("deviceName")).contains("Phone", "Laptop", "Tablet");
        var current = list.stream().filter(s -> Boolean.TRUE.equals(s.get("current"))).toList();
        assertThat(current).hasSize(1);
        assertThat(current.get(0).get("deviceName")).isEqualTo("Phone");
    }

    @Test
    @DisplayName("Làm mới token nhiều lần (kể cả trùng trong ân hạn) không làm một thiết bị hiện thành nhiều dòng")
    void refreshDoesNotDuplicateRows() {
        var acc = newVerifiedAccount();
        var phone = login(acc, "Phone");
        int before = sessions(phone.accessToken()).size();

        refresh(phone.refreshToken());
        refresh(phone.refreshToken());

        assertThat(sessions(phone.accessToken())).hasSize(before);
    }

    @Test
    @DisplayName("Đăng xuất một thiết bị khác: token và refresh của nó chết ngay, thiết bị mình vẫn dùng được")
    void logoutAnotherDevice() {
        var acc = newVerifiedAccount();
        var phone = login(acc, "Phone");
        var laptop = login(acc, "Laptop");
        UUID laptopFamily = familyOf(sessions(phone.accessToken()), "Laptop");

        var r = api.delete("/api/users/me/sessions/" + laptopFamily, phone.accessToken());

        assertThat(r.status()).isEqualTo(204);
        assertThat(me(laptop.accessToken()).status()).isEqualTo(401);
        assertThat(refresh(laptop.refreshToken()).status()).isEqualTo(401);
        assertThat(me(phone.accessToken()).status()).isEqualTo(200);
        assertThat(sessions(phone.accessToken())).extracting(s -> s.get("deviceName")).doesNotContain("Laptop");
    }

    @Test
    @DisplayName("Đăng xuất chính thiết bị đang dùng bằng danh sách: token của nó chết")
    void logoutCurrentDeviceViaList() {
        var acc = newVerifiedAccount();
        var phone = login(acc, "Phone");
        UUID own = phone.familyId(jwtService);

        assertThat(api.delete("/api/users/me/sessions/" + own, phone.accessToken()).status()).isEqualTo(204);

        assertThat(me(phone.accessToken()).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Họ không tồn tại: 404; định dạng sai: 400 (không phải 500)")
    void unknownOrMalformedFamily() {
        var acc = newVerifiedAccount();

        assertThat(api.delete("/api/users/me/sessions/" + UUID.randomUUID(), acc.accessToken()).status()).isEqualTo(404);
        assertThat(api.delete("/api/users/me/sessions/abc", acc.accessToken()).status()).isEqualTo(400);
    }

    @Test
    @DisplayName("KHÔNG đăng xuất được thiết bị của NGƯỜI KHÁC: 404 và thiết bị đó vẫn sống")
    void cannotLogoutSomeoneElsesDevice() {
        var victim = login(newVerifiedAccount(), "May nan nhan");
        var attacker = newVerifiedAccount();
        UUID victimFamily = victim.familyId(jwtService);

        var r = api.delete("/api/users/me/sessions/" + victimFamily, attacker.accessToken());

        assertThat(r.status()).isEqualTo(404);
        assertThat(me(victim.accessToken()).status()).isEqualTo(200);
        assertThat(refresh(victim.refreshToken()).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Danh sách thiết bị không lẫn của người khác, không lộ token")
    void listIsPerUser() {
        var a = login(newVerifiedAccount(), "May cua A");
        var b = login(newVerifiedAccount(), "May cua B");

        var listA = api.get("/api/users/me/sessions", a.accessToken());

        assertThat(listA.body()).contains("May cua A").doesNotContain("May cua B");
        assertThat(listA.body()).doesNotContain(a.refreshToken()).doesNotContain(a.accessToken())
                .doesNotContainIgnoringCase("tokenHash").doesNotContainIgnoringCase("token_hash");
        assertThat(sessions(b.accessToken()).stream().map(s -> s.get("deviceName"))).contains("May cua B");
    }
}

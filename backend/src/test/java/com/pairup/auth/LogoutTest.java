package com.pairup.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Đăng xuất một thiết bị / mọi thiết bị, và việc thu hồi access token có hiệu lực NGAY nhờ danh sách đen Redis. */
class LogoutTest extends IntegrationTest {

    @Test
    @DisplayName("Đăng xuất: 204, access token và refresh token của thiết bị đó chết ngay")
    void logoutKillsThisDevice() {
        var dev = login(newVerifiedAccount(), "Phone");
        assertThat(me(dev.accessToken()).status()).isEqualTo(200);

        assertThat(api.post("/api/auth/logout", null, dev.accessToken()).status()).isEqualTo(204);

        assertThat(me(dev.accessToken()).status()).as("không phải chờ 15 phút").isEqualTo(401);
        var r = refresh(dev.refreshToken());
        assertThat(r.status()).isEqualTo(401);
        assertThat(r.code()).isEqualTo("INVALID_REFRESH");
    }

    @Test
    @DisplayName("Đăng xuất thiết bị này không ảnh hưởng thiết bị khác của cùng người")
    void logoutLeavesOtherDevicesAlone() {
        var acc = newVerifiedAccount();
        var phone = login(acc, "Phone");
        var laptop = login(acc, "Laptop");

        api.post("/api/auth/logout", null, phone.accessToken());

        assertThat(me(laptop.accessToken()).status()).isEqualTo(200);
        assertThat(refresh(laptop.refreshToken()).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Đăng xuất hai lần hoặc không có token: lần sau 401")
    void logoutRequiresValidToken() {
        var dev = login(newVerifiedAccount(), "Phone");
        assertThat(api.post("/api/auth/logout", null, dev.accessToken()).status()).isEqualTo(204);
        assertThat(api.post("/api/auth/logout", null, dev.accessToken()).status()).isEqualTo(401);
        assertThat(api.post("/api/auth/logout", null).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Đăng nhập lại sau khi đăng xuất cùng thiết bị: token mới dùng được")
    void loginAfterLogout() {
        var acc = newVerifiedAccount();
        var first = login(acc, "Phone");
        api.post("/api/auth/logout", null, first.accessToken());

        var second = login(acc, "Phone");

        assertThat(me(second.accessToken()).status()).isEqualTo(200);
        assertThat(me(first.accessToken()).status()).as("token cũ vẫn chết").isEqualTo(401);
    }

    @Test
    @DisplayName("Đăng xuất MỌI thiết bị: mọi access/refresh token của người đó chết; người khác không bị ảnh hưởng")
    void logoutAll() {
        var acc = newVerifiedAccount();
        var x = login(acc, "X");
        var y = login(acc, "Y");
        var stranger = login(newVerifiedAccount(), "Z");

        assertThat(api.post("/api/auth/logout-all", null, x.accessToken()).status()).isEqualTo(204);

        assertThat(me(x.accessToken()).status()).isEqualTo(401);
        assertThat(me(y.accessToken()).status()).isEqualTo(401);
        assertThat(me(acc.accessToken()).status()).as("cả phiên lúc xác nhận email").isEqualTo(401);
        assertThat(refresh(x.refreshToken()).status()).isEqualTo(401);
        assertThat(refresh(y.refreshToken()).status()).isEqualTo(401);
        assertThat(me(stranger.accessToken()).status()).isEqualTo(200);
        assertThat(refresh(stranger.refreshToken()).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Đăng xuất mọi thiết bị KHÁC (keepCurrent=true): máy gọi vẫn dùng và làm mới được token; mọi máy khác (kể cả phiên lúc xác nhận email) chết; người khác không bị ảnh hưởng")
    void logoutOthersKeepsCurrentDevice() {
        var acc = newVerifiedAccount();                 // phiên đầu, lúc xác nhận email
        var x = login(acc, "X");
        var y = login(acc, "Y");
        var stranger = login(newVerifiedAccount(), "Z");

        assertThat(api.post("/api/auth/logout-all?keepCurrent=true", null, x.accessToken()).status()).isEqualTo(204);

        assertThat(me(x.accessToken()).status()).as("máy gọi vẫn dùng được").isEqualTo(200);
        var refreshed = refresh(x.refreshToken());
        assertThat(refreshed.status()).as("máy gọi vẫn làm mới được token").isEqualTo(200);
        assertThat(me(refreshed.at("$.accessToken")).status()).isEqualTo(200);
        assertThat(me(y.accessToken()).status()).isEqualTo(401);
        assertThat(refresh(y.refreshToken()).status()).isEqualTo(401);
        assertThat(me(acc.accessToken()).status()).as("phiên lúc xác nhận email").isEqualTo(401);
        assertThat(refresh(acc.refreshToken()).status()).isEqualTo(401);
        assertThat(me(stranger.accessToken()).status()).as("người khác").isEqualTo(200);
    }

    @Test
    @DisplayName("Sau đăng xuất mọi thiết bị khác: danh sách thiết bị chỉ còn máy gọi (current), và đăng nhập thêm máy mới sau đó không bị chặn nhầm")
    void logoutOthersLeavesOnlyCurrentSession() {
        var acc = newVerifiedAccount();
        var x = login(acc, "X");
        login(acc, "Y");
        login(acc, "Y2");

        api.post("/api/auth/logout-all?keepCurrent=true", null, x.accessToken());

        var sessions = api.get("/api/users/me/sessions", x.accessToken());
        assertThat(sessions.status()).isEqualTo(200);
        assertThat(sessions.<java.util.List<Object>>at("$")).hasSize(1);
        assertThat(sessions.<String>at("$[0].deviceName")).isEqualTo("X");
        assertThat(sessions.<Boolean>at("$[0].current")).isTrue();
        var later = login(acc, "Moi");
        assertThat(me(later.accessToken()).status()).as("máy đăng nhập sau đó").isEqualTo(200);
        assertThat(me(x.accessToken()).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("keepCurrent=true khi không có máy nào khác, hoặc gọi lặp lại: 204 và không đổi gì")
    void logoutOthersWithNothingToDoIsHarmless() {
        var acc = newVerifiedAccount();

        assertThat(api.post("/api/auth/logout-all?keepCurrent=true", null, acc.accessToken()).status()).isEqualTo(204);
        assertThat(api.post("/api/auth/logout-all?keepCurrent=true", null, acc.accessToken()).status()).isEqualTo(204);

        assertThat(me(acc.accessToken()).status()).isEqualTo(200);
        assertThat(refresh(acc.refreshToken()).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("keepCurrent=false nói rõ ra, hoặc không truyền: vẫn đăng xuất TẤT CẢ, kể cả máy gọi (hành vi cũ không đổi); sau đó keepCurrent=true không cứu được máy đã chết")
    void keepCurrentFalseStillLogsOutEverything() {
        var acc = newVerifiedAccount();
        var x = login(acc, "X");
        var y = login(acc, "Y");

        assertThat(api.post("/api/auth/logout-all?keepCurrent=false", null, x.accessToken()).status()).isEqualTo(204);

        assertThat(me(x.accessToken()).status()).isEqualTo(401);
        assertThat(me(y.accessToken()).status()).isEqualTo(401);
        assertThat(api.post("/api/auth/logout-all?keepCurrent=true", null, x.accessToken()).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("keepCurrent sai kiểu: 400; chưa đăng nhập: 401")
    void logoutOthersValidation() {
        var acc = newVerifiedAccount();

        var bad = api.post("/api/auth/logout-all?keepCurrent=maybe", null, acc.accessToken());

        assertThat(bad.status()).isEqualTo(400);
        assertThat(bad.code()).isEqualTo("VALIDATION_ERROR");
        assertThat(me(acc.accessToken()).status()).as("không bị đăng xuất nhầm").isEqualTo(200);
        assertThat(api.post("/api/auth/logout-all?keepCurrent=true", "{}").status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Sau đăng xuất mọi thiết bị, đăng nhập lại dùng bình thường (token mới không bị chặn nhầm)")
    void loginAfterLogoutAll() {
        var acc = newVerifiedAccount();
        var dev = login(acc, "X");
        api.post("/api/auth/logout-all", null, dev.accessToken());

        for (int i = 0; i < 3; i++) {               // lặp để bắt lỗi "cùng một mili giây" nếu có
            var fresh = login(acc, "Moi" + i);
            assertThat(me(fresh.accessToken()).status()).as("lần %d", i).isEqualTo(200);
            api.post("/api/auth/logout-all", null, fresh.accessToken());
        }
    }

    @Test
    @DisplayName("Redis lưu đúng khóa thu hồi và có hạn sống (không phình mãi)")
    void redisKeysHaveTtl() {
        var acc = newVerifiedAccount();
        var phone = login(acc, "Phone");
        var laptop = login(acc, "Laptop");
        String familyKey = "auth:deny:fid:" + phone.familyId(jwtService);
        String userKey = "auth:revoked-before:" + userId(acc.email());
        assertThat(redis.hasKey(familyKey)).isFalse();

        api.post("/api/auth/logout", null, phone.accessToken());
        assertThat(redis.hasKey(familyKey)).isTrue();
        assertThat(redis.getExpire(familyKey)).as("hạn sống = 15 phút + 1 phút").isBetween(1L, 960L);

        assertThat(redis.hasKey(userKey)).isFalse();
        api.post("/api/auth/logout-all", null, laptop.accessToken());
        assertThat(redis.hasKey(userKey)).isTrue();
        assertThat(redis.getExpire(userKey)).isBetween(1L, 960L);
    }
}

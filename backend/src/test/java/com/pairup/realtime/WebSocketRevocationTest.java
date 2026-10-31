package com.pairup.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.pairup.support.IntegrationTest;
import com.pairup.support.Json;
import com.pairup.support.RawStomp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;

/**
 * Phần "D": khi phiên bị thu hồi thì server ĐÓNG NGAY các kết nối WebSocket đang mở (mã 4401 REVOKED), không chờ kết nối tự hết
 * hạn; kết nối đủ 24 giờ thì bị đóng (mã 4408 MAX_AGE); kết nối đứt thì sổ được dọn; một người có giới hạn số kết nối.
 */
class WebSocketRevocationTest extends IntegrationTest {

    private static final Duration WAIT = Duration.ofSeconds(5);
    private static final Duration QUIET = Duration.ofMillis(800);

    private void assertClosedRevoked(RawStomp ws, String what) throws Exception {
        CloseStatus status = ws.awaitClose(WAIT);
        assertThat(status).as("%s: kết nối phải bị đóng", what).isNotNull();
        assertThat(status.getCode()).as("%s: mã đóng", what).isEqualTo(4401);
        assertThat(status.getReason()).isEqualTo("REVOKED");
    }

    private void assertStaysOpen(RawStomp ws, String what) throws Exception {
        assertThat(ws.awaitClose(QUIET)).as("%s: kết nối không được bị đóng", what).isNull();
        assertThat(ws.isOpen()).isTrue();
    }

    // ------------------------------------------------------------------ đóng khi thu hồi

    @Test
    @DisplayName("Đăng xuất một thiết bị: kết nối của thiết bị đó bị đóng ngay (4401), thiết bị khác của cùng người vẫn mở")
    void logoutClosesThisDeviceOnly() throws Exception {
        var acc = newVerifiedAccount();
        var phone = login(acc, "Phone");
        var laptop = login(acc, "Laptop");
        RawStomp phoneWs = wsConnect(phone.accessToken());
        RawStomp laptopWs = wsConnect(laptop.accessToken());

        assertThat(api.post("/api/auth/logout", null, phone.accessToken()).status()).isEqualTo(204);

        assertClosedRevoked(phoneWs, "điện thoại đã đăng xuất");
        assertStaysOpen(laptopWs, "laptop");
    }

    @Test
    @DisplayName("Đăng xuất mọi thiết bị: mọi kết nối của người đó bị đóng, kết nối người khác vẫn mở")
    void logoutAllClosesEverything() throws Exception {
        var acc = newVerifiedAccount();
        var phone = login(acc, "Phone");
        var laptop = login(acc, "Laptop");
        RawStomp phoneWs = wsConnect(phone.accessToken());
        RawStomp laptopWs = wsConnect(laptop.accessToken());
        RawStomp strangerWs = wsConnect(newVerifiedAccount().accessToken());

        api.post("/api/auth/logout-all", null, phone.accessToken());

        assertClosedRevoked(phoneWs, "điện thoại");
        assertClosedRevoked(laptopWs, "laptop");
        assertStaysOpen(strangerWs, "người khác");
    }

    @Test
    @DisplayName("Đăng xuất mọi thiết bị KHÁC: kết nối của các máy khác bị đóng, kết nối của máy đang gọi và của người khác vẫn mở")
    void logoutOthersClosesOnlyOtherDevices() throws Exception {
        var acc = newVerifiedAccount();
        var phone = login(acc, "Phone");
        var laptop = login(acc, "Laptop");
        RawStomp phoneWs = wsConnect(phone.accessToken());
        RawStomp laptopWs = wsConnect(laptop.accessToken());
        RawStomp strangerWs = wsConnect(newVerifiedAccount().accessToken());

        api.post("/api/auth/logout-all?keepCurrent=true", null, phone.accessToken());

        assertClosedRevoked(laptopWs, "laptop (máy khác)");
        assertStaysOpen(phoneWs, "điện thoại (máy đang gọi)");
        assertStaysOpen(strangerWs, "người khác");
    }

    @Test
    @DisplayName("Đổi mật khẩu: mọi kết nối cũ bị đóng; kết nối mở lại bằng token MỚI nhận được thì vẫn mở")
    void changePasswordClosesOldConnections() throws Exception {
        var acc = newVerifiedAccount();
        var phone = login(acc, "Phone");
        var laptop = login(acc, "Laptop");
        RawStomp phoneWs = wsConnect(phone.accessToken());
        RawStomp laptopWs = wsConnect(laptop.accessToken());

        var changed = api.put("/api/users/me/password",
                Json.of("currentPassword", PASSWORD, "newPassword", NEW_PASSWORD), phone.accessToken());
        assertThat(changed.status()).isEqualTo(200);

        assertClosedRevoked(phoneWs, "kết nối cũ của thiết bị đổi mật khẩu");
        assertClosedRevoked(laptopWs, "thiết bị khác");
        RawStomp fresh = wsConnect(changed.at("$.accessToken"));
        assertStaysOpen(fresh, "kết nối mới bằng token mới");
    }

    @Test
    @DisplayName("Quên mật khẩu rồi đặt lại: mọi kết nối cũ bị đóng")
    void resetPasswordClosesConnections() throws Exception {
        var acc = newVerifiedAccount();
        RawStomp ws = wsConnect(acc.accessToken());
        int before = mail.count(acc.email());
        api.post("/api/auth/forgot-password", Json.of("email", acc.email()));
        String code = awaitCode(acc.email(), before);
        String resetToken = api.post("/api/auth/verify-reset-code", Json.of("email", acc.email(), "code", code))
                .at("$.resetToken");

        assertThat(api.post("/api/auth/reset-password",
                Json.of("resetToken", resetToken, "newPassword", NEW_PASSWORD)).status()).isEqualTo(204);

        assertClosedRevoked(ws, "sau đặt lại mật khẩu");
    }

    @Test
    @DisplayName("Đăng xuất thiết bị khác từ danh sách thiết bị: kết nối của thiết bị bị đăng xuất bị đóng")
    void revokingASessionClosesItsConnection() throws Exception {
        var acc = newVerifiedAccount();
        var phone = login(acc, "Phone");
        var laptop = login(acc, "Laptop");
        RawStomp laptopWs = wsConnect(laptop.accessToken());
        RawStomp phoneWs = wsConnect(phone.accessToken());

        UUID laptopFamily = laptop.familyId(jwtService);
        assertThat(api.delete("/api/users/me/sessions/" + laptopFamily, phone.accessToken()).status()).isEqualTo(204);

        assertClosedRevoked(laptopWs, "laptop bị đăng xuất từ xa");
        assertStaysOpen(phoneWs, "điện thoại");
    }

    @Test
    @DisplayName("Phát hiện dùng lại refresh token cũ (nghi bị đánh cắp): kết nối của thiết bị đó bị đóng")
    void refreshTokenReuseClosesConnection() throws Exception {
        var dev = login(newVerifiedAccount(), "Phone");
        var rotated = refresh(dev.refreshToken());
        RawStomp ws = wsConnect(rotated.at("$.accessToken"));
        jdbc.update("update refresh_token set used_at = now() - interval '1 minute' where token_hash = ?",
                sha256(dev.refreshToken()));

        assertThat(refresh(dev.refreshToken()).code()).isEqualTo("REFRESH_REUSED");

        assertClosedRevoked(ws, "sau khi phát hiện dùng lại token");
    }

    @Test
    @DisplayName("Bị đóng vì thu hồi thì nối lại bằng token cũ KHÔNG được, token mới sau đăng nhập lại thì được")
    void cannotReconnectWithRevokedToken() throws Exception {
        var acc = newVerifiedAccount();
        var dev = login(acc, "Phone");
        RawStomp ws = wsConnect(dev.accessToken());
        api.post("/api/auth/logout", null, dev.accessToken());
        assertClosedRevoked(ws, "đăng xuất");

        RawStomp retry = wsOpen();
        assertThat(retry.connect(dev.accessToken()).command()).isEqualTo("ERROR");

        RawStomp again = wsConnect(login(acc, "Phone").accessToken());
        assertStaysOpen(again, "đăng nhập lại");
    }

    // ------------------------------------------------------------------ tuổi tối đa

    @Test
    @DisplayName("Kết nối đủ 24 giờ bị đóng (4408 MAX_AGE); chưa đủ tuổi thì không đóng")
    void maxAge() throws Exception {
        RawStomp ws = wsConnect(newVerifiedAccount().accessToken());

        wsRegistry.closeExpired(Instant.now().plus(Duration.ofHours(23)));
        assertStaysOpen(ws, "mới 23 giờ");

        wsRegistry.closeExpired(Instant.now().plus(Duration.ofHours(25)));
        CloseStatus status = ws.awaitClose(WAIT);
        assertThat(status).isNotNull();
        assertThat(status.getCode()).isEqualTo(4408);
        assertThat(status.getReason()).isEqualTo("MAX_AGE");
    }

    @Test
    @DisplayName("Đóng vì đủ tuổi rồi nối lại bình thường bằng token còn hạn")
    void reconnectAfterMaxAge() throws Exception {
        var acc = newVerifiedAccount();
        RawStomp first = wsConnect(acc.accessToken());
        wsRegistry.closeExpired(Instant.now().plus(Duration.ofHours(25)));
        assertThat(first.awaitClose(WAIT)).isNotNull();

        RawStomp second = wsConnect(acc.accessToken());
        second.subscribe("sub-0", "/user/queue/pong");
        second.sendTo("/app/ping", "{\"echo\":\"đã nối lại\"}");

        assertThat(second.awaitFrame("MESSAGE", WAIT).body()).contains("đã nối lại");
    }

    // ------------------------------------------------------------------ dọn sổ và giới hạn

    @Test
    @DisplayName("Kết nối đứt (app đóng hoặc mất mạng): sổ được dọn sạch")
    void registryCleanedWhenConnectionDrops() throws Exception {
        var acc = newVerifiedAccount();
        RawStomp ws = wsConnect(acc.accessToken());
        assertThat(wsRegistry.countOf(userId(acc.email()))).isEqualTo(1);

        ws.close();

        await().atMost(WAIT).until(() -> wsRegistry.countOf(userId(acc.email())) == 0);
    }

    @Test
    @DisplayName("Rớt rồi nối lại: kết nối cũ biến mất khỏi sổ, kết nối mới đăng ký lại kênh và nhận tin bình thường")
    void reconnectWorks() throws Exception {
        var acc = newVerifiedAccount();
        RawStomp old = wsConnect(acc.accessToken());
        old.subscribe("sub-0", "/user/queue/notice");
        old.close();
        await().atMost(WAIT).until(() -> wsRegistry.size() == 0);

        RawStomp fresh = wsConnect(acc.accessToken());
        fresh.subscribe("sub-0", "/user/queue/notice");
        Thread.sleep(300);
        messaging.convertAndSendToUser(String.valueOf(userId(acc.email())), "/queue/notice", java.util.Map.of("n", 1));

        assertThat(fresh.awaitFrame("MESSAGE", WAIT)).isNotNull();
        assertThat(wsRegistry.size()).isEqualTo(1);
    }

    @Test
    @DisplayName("Một người mở tối đa 5 kết nối: kết nối thứ 6 bị ERROR TOO_MANY_CONNECTIONS; người khác không bị ảnh hưởng; đóng bớt thì mở lại được")
    void connectionCapPerUser() throws Exception {
        var acc = newVerifiedAccount();
        RawStomp[] open = new RawStomp[5];
        for (int i = 0; i < 5; i++) {
            open[i] = wsConnect(acc.accessToken());
        }

        RawStomp sixth = wsOpen();
        var reply = sixth.connect(acc.accessToken());
        assertThat(reply.command()).isEqualTo("ERROR");
        assertThat(reply.header("message")).isEqualTo("TOO_MANY_CONNECTIONS");
        assertThat(sixth.awaitClose(WAIT)).isNotNull();

        assertThat(wsConnect(newVerifiedAccount().accessToken()).isOpen()).as("người khác").isTrue();

        open[0].close();
        await().atMost(WAIT).until(() -> wsRegistry.countOf(userId(acc.email())) == 4);
        assertThat(wsConnect(acc.accessToken()).isOpen()).as("sau khi đóng bớt một kết nối").isTrue();
    }
}

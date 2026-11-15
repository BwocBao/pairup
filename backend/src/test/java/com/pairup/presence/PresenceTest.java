package com.pairup.presence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import com.pairup.support.AdminTestBase;
import com.pairup.support.RawStomp;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Trạng thái online giữa BẠN BÈ: danh sách cuộc trò chuyện (peerOnline), sự kiện WebSocket PRESENCE, công tắc "Hiện trạng thái online", chặn, hủy bạn
 * và số bạn online ở Mục tiêu hôm nay. Thời gian chờ báo offline trong test là 2 giây (pairup.presence.offline-grace ở IntegrationTest).
 */
class PresenceTest extends AdminTestBase {

    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final Duration GRACE_PLUS = Duration.ofSeconds(4);

    // ------------------------------------------------------------------ tiện ích

    /** Kết nối (đang online) mà không đăng ký kênh nào. */
    private RawStomp online(Account who) throws Exception {
        return wsConnect(who.accessToken());
    }

    /** Kết nối và đăng ký /user/queue/presence, chờ server ghi nhận đăng ký. */
    private RawStomp presenceSocket(Account who) throws Exception {
        long uid = userId(who.email());
        long before = subscriptionCount(uid, "/user/queue/presence");
        RawStomp ws = wsConnect(who.accessToken());
        ws.subscribe("presence-" + SEQ.incrementAndGet(), "/user/queue/presence");
        awaitSubscribed(uid, "/user/queue/presence", (int) before + 1);
        return ws;
    }

    /** Sự kiện PRESENCE kế tiếp (JSON), hoặc null nếu quá hạn. */
    private String next(RawStomp ws, Duration timeout) throws InterruptedException {
        var frame = ws.awaitFrame("MESSAGE", timeout);
        return frame == null ? null : frame.body();
    }

    private static boolean userIs(String event, Account who, long id, boolean online) {
        return event != null && ((Number) JsonPath.read(event, "$.userId")).longValue() == id
                && (Boolean) JsonPath.read(event, "$.online") == online && "PRESENCE".equals(JsonPath.read(event, "$.type"));
    }

    private boolean peerOnline(Account viewer, long conv) {
        var r = api.get("/api/conversations", viewer.accessToken());
        List<Boolean> v = r.at("$[?(@.id == " + conv + ")].peerOnline");
        return v.get(0);
    }

    private void setShowOnline(Account who, boolean value) {
        assertThat(api.put("/api/users/me/settings", "{\"showOnline\":" + value + "}", who.accessToken()).status()).isEqualTo(200);
    }

    /** Hai người đã là bạn. */
    private long friends(Account a, Account b) {
        return makeFriends(a, b);
    }

    private long onlineFriends(Account who) {
        return api.get("/api/goals/today", who.accessToken()).<Number>at("$.onlineFriends").longValue();
    }

    // ------------------------------------------------------------------ danh sách cuộc trò chuyện

    @Test
    @DisplayName("Bạn bè: peerOnline là false khi người kia chưa kết nối, true khi họ đang kết nối, lại false khi họ đóng kết nối")
    void friendOnlineInList() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        assertThat(peerOnline(a, conv)).isFalse();

        try (RawStomp ws = online(b)) {
            assertThat(peerOnline(a, conv)).isTrue();
            assertThat(peerOnline(b, conv)).as("a chưa kết nối").isFalse();
        }
        await().atMost(WAIT).until(() -> !peerOnline(a, conv));
    }

    @Test
    @DisplayName("Người lạ (chưa là bạn) không bao giờ thấy nhau online, dù người kia đang kết nối")
    void strangersNeverSeeOnline() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);

        try (RawStomp ws = online(b)) {
            assertThat(peerOnline(a, conv)).isFalse();
        }
    }

    @Test
    @DisplayName("Lời mời kết bạn chưa được chấp nhận thì vẫn chưa thấy nhau online")
    void pendingRequestIsNotFriendship() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        assertThat(api.post("/api/conversations/" + conv + "/friend-request", null, a.accessToken()).status()).isEqualTo(200);

        try (RawStomp ws = online(b)) {
            assertThat(peerOnline(a, conv)).isFalse();
        }
    }

    @Test
    @DisplayName("Công tắc 'Hiện trạng thái online': tắt thì bạn bè thấy offline dù đang kết nối, bật lại thì thấy online")
    void showOnlineSwitchHidesPresence() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);

        try (RawStomp ws = online(b)) {
            assertThat(peerOnline(a, conv)).isTrue();
            setShowOnline(b, false);
            assertThat(peerOnline(a, conv)).isFalse();
            setShowOnline(b, true);
            assertThat(peerOnline(a, conv)).isTrue();
        }
    }

    @Test
    @DisplayName("Chặn nhau thì không thấy nhau online (cả hai chiều); bỏ chặn thì thấy lại")
    void blockHidesPresence() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);

        try (RawStomp wa = online(a); RawStomp wb = online(b)) {
            assertThat(peerOnline(a, conv)).isTrue();
            assertThat(peerOnline(b, conv)).isTrue();
            assertThat(api.post("/api/conversations/" + conv + "/block", null, a.accessToken()).status()).isEqualTo(204);

            assertThat(peerOnline(a, conv)).as("người chặn không thấy").isFalse();
            assertThat(peerOnline(b, conv)).as("người bị chặn không thấy").isFalse();

            assertThat(api.post("/api/conversations/" + conv + "/unblock", null, a.accessToken()).status()).isEqualTo(204);
            assertThat(peerOnline(a, conv)).isTrue();
        }
    }

    @Test
    @DisplayName("Nhiều thiết bị: còn một kết nối thì vẫn online, đóng hết mới offline")
    void multipleDevices() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);

        RawStomp first = online(b);
        try (RawStomp second = online(b)) {
            first.close();
            await().during(Duration.ofMillis(800)).atMost(WAIT).until(() -> peerOnline(a, conv));
        }
        await().atMost(WAIT).until(() -> !peerOnline(a, conv));
    }

    // ------------------------------------------------------------------ sự kiện PRESENCE

    @Test
    @DisplayName("Bạn bè kết nối thì người kia nhận PRESENCE online ngay")
    void friendConnectsPushesOnline() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        friends(a, b);

        try (RawStomp wa = presenceSocket(a); RawStomp wb = online(b)) {
            String event = next(wa, WAIT);
            assertThat(userIs(event, b, userId(b.email()), true)).as("sự kiện nhận được: %s", event).isTrue();
        }
    }

    @Test
    @DisplayName("Bạn bè đóng kết nối thì sau thời gian chờ người kia nhận PRESENCE offline")
    void friendDisconnectsPushesOfflineAfterGrace() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        friends(a, b);

        try (RawStomp wa = presenceSocket(a)) {
            RawStomp wb = online(b);
            assertThat(userIs(next(wa, WAIT), b, userId(b.email()), true)).isTrue();
            wb.close();

            assertThat(next(wa, Duration.ofMillis(900))).as("chưa hết thời gian chờ thì chưa báo offline").isNull();
            String event = next(wa, GRACE_PLUS);
            assertThat(userIs(event, b, userId(b.email()), false)).as("sự kiện nhận được: %s", event).isTrue();
        }
    }

    @Test
    @DisplayName("Mạng chập chờn: đóng rồi nối lại trong thời gian chờ thì bạn bè KHÔNG nhận offline (chấm xanh không nhấp nháy)")
    void quickReconnectDoesNotFlicker() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        friends(a, b);

        try (RawStomp wa = presenceSocket(a)) {
            RawStomp first = online(b);
            assertThat(userIs(next(wa, WAIT), b, userId(b.email()), true)).isTrue();
            first.close();
            await().atMost(WAIT).until(() -> !wsRegistry.isOnline(userId(b.email())));
            try (RawStomp second = online(b)) {
                assertThat(next(wa, GRACE_PLUS)).as("không có sự kiện nào trong và sau thời gian chờ").isNull();
                assertThat(wsRegistry.isOnline(userId(b.email()))).isTrue();
            }
        }
    }

    @Test
    @DisplayName("Người lạ không nhận PRESENCE của người khác; bạn bè thì có")
    void onlyFriendsReceiveEvents() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var stranger = newVerifiedAccount();
        friends(a, b);
        openConv(stranger, b);

        try (RawStomp ws = presenceSocket(stranger); RawStomp wa = presenceSocket(a); RawStomp wb = online(b)) {
            assertThat(userIs(next(wa, WAIT), b, userId(b.email()), true)).isTrue();
            assertThat(next(ws, Duration.ofMillis(900))).isNull();
        }
    }

    @Test
    @DisplayName("Người đã tắt công tắc hiện online thì kết nối không bị báo cho bạn bè")
    void hiddenUserIsNotAnnounced() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        setShowOnline(b, false);
        Thread.sleep(500);        // việc rút trạng thái (báo offline cho bạn bè đang online) chạy nền: chờ xong rồi mới mở kết nối, để nó không lẫn vào phép kiểm tra

        try (RawStomp wa = presenceSocket(a); RawStomp wb = online(b)) {
            assertThat(next(wa, Duration.ofMillis(1200))).isNull();
            assertThat(peerOnline(a, conv)).isFalse();
        }
    }

    @Test
    @DisplayName("Đổi công tắc khi đang online: tắt thì bạn bè nhận offline ngay, bật lại thì nhận online")
    void switchPushesEvents() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        friends(a, b);

        try (RawStomp wa = presenceSocket(a); RawStomp wb = online(b)) {
            assertThat(userIs(next(wa, WAIT), b, userId(b.email()), true)).isTrue();

            setShowOnline(b, false);
            assertThat(userIs(next(wa, WAIT), b, userId(b.email()), false)).isTrue();

            setShowOnline(b, true);
            assertThat(userIs(next(wa, WAIT), b, userId(b.email()), true)).isTrue();

            setShowOnline(b, true);
            assertThat(next(wa, Duration.ofMillis(900))).as("công tắc không đổi thật thì không báo").isNull();
        }
    }

    @Test
    @DisplayName("Vừa thành bạn khi cả hai đang online: mỗi người nhận PRESENCE online của người kia")
    void becomingFriendsExchangesPresence() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);

        try (RawStomp wa = presenceSocket(a); RawStomp wb = presenceSocket(b)) {
            assertThat(api.post("/api/conversations/" + conv + "/friend-request", null, a.accessToken()).status()).isEqualTo(200);
            assertThat(api.post("/api/conversations/" + conv + "/friend-request/accept", null, b.accessToken()).status()).isEqualTo(200);

            assertThat(userIs(next(wa, WAIT), a, userId(b.email()), true)).as("a thấy b").isTrue();
            assertThat(userIs(next(wb, WAIT), b, userId(a.email()), true)).as("b thấy a").isTrue();
        }
    }

    @Test
    @DisplayName("Hủy bạn khi cả hai đang online: mỗi người nhận PRESENCE offline của người kia")
    void unfriendPushesOffline() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);

        try (RawStomp wa = presenceSocket(a); RawStomp wb = presenceSocket(b)) {
            assertThat(userIs(next(wa, WAIT), b, userId(b.email()), true)).as("b vừa kết nối sau a").isTrue();
            assertThat(api.delete("/api/conversations/" + conv + "/friend", a.accessToken()).status()).isEqualTo(200);

            assertThat(userIs(next(wa, WAIT), a, userId(b.email()), false)).isTrue();
            assertThat(userIs(next(wb, WAIT), b, userId(a.email()), false)).isTrue();
            assertThat(peerOnline(a, conv)).isFalse();
        }
    }

    @Test
    @DisplayName("Chặn khi cả hai đang online: mỗi người nhận PRESENCE offline của người kia")
    void blockPushesOffline() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);

        try (RawStomp wa = presenceSocket(a); RawStomp wb = presenceSocket(b)) {
            assertThat(userIs(next(wa, WAIT), b, userId(b.email()), true)).as("b vừa kết nối sau a").isTrue();
            assertThat(api.post("/api/conversations/" + conv + "/block", null, a.accessToken()).status()).isEqualTo(204);

            assertThat(userIs(next(wa, WAIT), a, userId(b.email()), false)).isTrue();
            assertThat(userIs(next(wb, WAIT), b, userId(a.email()), false)).isTrue();
        }
    }

    // ------------------------------------------------------------------ số bạn online (Mục tiêu hôm nay)

    @Test
    @DisplayName("Mục tiêu hôm nay: onlineFriends chỉ đếm bạn bè đang online, chưa tắt công tắc, không chặn; không đếm người lạ")
    void onlineFriendsCount() throws Exception {
        var me = newVerifiedAccount();
        var f1 = newVerifiedAccount();
        var f2 = newVerifiedAccount();
        var hidden = newVerifiedAccount();
        var blockedFriend = newVerifiedAccount();
        var offlineFriend = newVerifiedAccount();
        var stranger = newVerifiedAccount();
        friends(me, f1);
        friends(me, f2);
        friends(me, hidden);
        long blockedConv = friends(me, blockedFriend);
        friends(me, offlineFriend);
        openConv(me, stranger);
        setShowOnline(hidden, false);
        assertThat(api.post("/api/conversations/" + blockedConv + "/block", null, me.accessToken()).status()).isEqualTo(204);
        assertThat(onlineFriends(me)).isZero();

        try (RawStomp w1 = online(f1); RawStomp w2 = online(f2); RawStomp wh = online(hidden); RawStomp wb = online(blockedFriend);
             RawStomp ws = online(stranger)) {
            assertThat(onlineFriends(me)).isEqualTo(2);
        }
    }
}

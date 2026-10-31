package com.pairup.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.pairup.notification.service.NotificationCleanupJob;
import com.pairup.support.CapturingPushSender.Sent;
import com.pairup.support.ChatTestBase;
import com.pairup.support.DmSocket;
import com.pairup.support.Json;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Thông báo đẩy FCM cho tin nhắn mới và kết bạn (NotificationPushPublisher), và việc dọn thông báo cũ (NotificationCleanupJob).
 * Mọi test gửi tin / kết bạn bằng API và WebSocket THẬT; FCM là bộ gửi giả giữ lại mọi tin "đã gửi" để kiểm.
 */
class NotificationPushTest extends ChatTestBase {

    @Autowired private NotificationCleanupJob cleanup;

    // ------------------------------------------------------------------ hàm hỗ trợ

    private void register(Account who, String fcmToken) {
        assertThat(api.post("/api/notifications/register-token", Json.of("fcmToken", fcmToken), who.accessToken()).status()).isEqualTo(204);
    }

    private void setPushEnabled(Account who, boolean enabled) {
        assertThat(api.put("/api/users/me/settings", Json.of("pushEnabled", enabled), who.accessToken()).status()).isEqualTo(200);
    }

    /** Chờ các thông báo đẩy đang trong hàng chờ gửi xong rồi trả những cái loại {@code type} tới máy {@code token}. */
    private List<Sent> pushes(String token, String type) {
        awaitPushIdle();
        return push.to(token, type);
    }

    /** a gửi một tin cho cuộc trò chuyện {@code conv} qua WebSocket và chờ server xác nhận (ACK). */
    private void sendMessage(DmSocket sender, long conv, String content) throws Exception {
        String clientMsgId = UUID.randomUUID().toString();
        sender.send(conv, clientMsgId, content);
        assertThat(sender.awaitEvent("ACK", WAIT)).as("ACK của tin '%s'", content).isNotNull();
    }

    // ------------------------------------------------------------------ tin nhắn

    @Test
    @DisplayName("Người nhận offline (có mã FCM) nhận thông báo đẩy MESSAGE: tên người gửi, đoạn đầu tin, số tin chưa đọc, khóa gộp theo cuộc trò chuyện")
    void offlineRecipientGetsMessagePush() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        register(b, "tok-b");
        DmSocket sa = dmSocket(a);

        sendMessage(sa, conv, "Hi, how are you?");

        await().atMost(WAIT).untilAsserted(() -> assertThat(push.to("tok-b", "MESSAGE")).hasSize(1));
        Sent sent = push.to("tok-b", "MESSAGE").get(0);
        assertThat(sent.data()).containsEntry("conversationId", String.valueOf(conv))
                .containsEntry("senderId", String.valueOf(userId(a.email())))
                .containsEntry("senderName", "Ten Test")
                .containsEntry("senderAvatar", "")
                .containsEntry("preview", "Hi, how are you?")
                .containsEntry("unreadCount", "1")
                .containsKey("messageId");
        assertThat(sent.urgent()).isTrue();
        assertThat(sent.ttl()).isEqualTo(Duration.ofDays(1));
        assertThat(sent.collapseKey()).isEqualTo("msg-" + conv);
        assertThat(push.to("tok-a", "MESSAGE")).as("người gửi không nhận thông báo về tin của chính mình").isEmpty();
    }

    @Test
    @DisplayName("Nhiều tin liên tiếp: mỗi tin một thông báo cùng khóa gộp, số chưa đọc tăng dần (app cập nhật MỘT thông báo 'N tin nhắn mới')")
    void unreadCountGrows() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        register(b, "tok-b");
        DmSocket sa = dmSocket(a);

        sendMessage(sa, conv, "one");
        sendMessage(sa, conv, "two");
        sendMessage(sa, conv, "three");

        await().atMost(WAIT).untilAsserted(() -> assertThat(push.to("tok-b", "MESSAGE")).hasSize(3));
        List<Sent> all = push.to("tok-b", "MESSAGE");
        assertThat(all).extracting(s -> s.data().get("unreadCount")).containsExactlyInAnyOrder("1", "2", "3");
        assertThat(all).extracting(Sent::collapseKey).containsOnly("msg-" + conv);
    }

    @Test
    @DisplayName("Hai cuộc trò chuyện khác nhau dùng hai khóa gộp khác nhau (không đè thông báo của nhau)")
    void differentConversationsDifferentCollapseKeys() throws Exception {
        var a = newVerifiedAccount();
        var c = newVerifiedAccount();
        var b = newVerifiedAccount();
        long convA = openConv(a, b);
        long convC = openConv(c, b);
        register(b, "tok-b");
        DmSocket sa = dmSocket(a);
        DmSocket sc = dmSocket(c);

        sendMessage(sa, convA, "from a");
        sendMessage(sc, convC, "from c");

        await().atMost(WAIT).untilAsserted(() -> assertThat(push.to("tok-b", "MESSAGE")).hasSize(2));
        assertThat(push.to("tok-b", "MESSAGE")).extracting(Sent::collapseKey).containsExactlyInAnyOrder("msg-" + convA, "msg-" + convC);
    }

    @Test
    @DisplayName("Người nhận đang mở app (có kết nối WebSocket) thì KHÔNG đẩy FCM, họ đã nhận tin qua WebSocket")
    void onlineRecipientGetsNoPush() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        register(b, "tok-b");
        DmSocket sa = dmSocket(a);
        DmSocket sb = dmSocket(b);

        sendMessage(sa, conv, "you are online");

        assertThat(sb.awaitEvent("MESSAGE", WAIT)).as("nhận qua WebSocket").isNotNull();
        assertThat(pushes("tok-b", "MESSAGE")).isEmpty();
    }

    @Test
    @DisplayName("Người nhận đã tắt thông báo đẩy (pushEnabled=false) thì không nhận FCM tin nhắn; bật lại thì nhận")
    void pushDisabledSuppressesMessagePush() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        register(b, "tok-b");
        DmSocket sa = dmSocket(a);
        setPushEnabled(b, false);

        sendMessage(sa, conv, "muted");
        assertThat(pushes("tok-b", "MESSAGE")).isEmpty();

        setPushEnabled(b, true);
        sendMessage(sa, conv, "unmuted");
        await().atMost(WAIT).untilAsserted(() -> assertThat(push.to("tok-b", "MESSAGE")).hasSize(1));
        assertThat(push.to("tok-b", "MESSAGE").get(0).data().get("preview")).isEqualTo("unmuted");
    }

    @Test
    @DisplayName("Tắt thông báo đẩy vẫn nhận cuộc gọi đến (CALL_INVITE), nếu không sẽ lỡ cuộc gọi mà không biết")
    void pushDisabledStillRingsForCalls() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        assertThat(api.post("/api/conversations/" + conv + "/friend-request", null, a.accessToken()).status()).isEqualTo(200);
        assertThat(api.post("/api/conversations/" + conv + "/friend-request/accept", null, b.accessToken()).status()).isEqualTo(200);
        register(b, "tok-b");
        setPushEnabled(b, false);
        awaitPushIdle();
        push.clear();

        assertThat(api.post("/api/conversations/" + conv + "/call", null, a.accessToken()).status()).isEqualTo(201);

        await().atMost(WAIT).untilAsserted(() -> assertThat(push.to("tok-b", "CALL_INVITE")).hasSize(1));
    }

    @Test
    @DisplayName("Gửi lại đúng tin đó (cùng clientMsgId, do mạng chập chờn) không tạo thông báo đẩy thứ hai")
    void duplicateSendDoesNotPushTwice() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        register(b, "tok-b");
        DmSocket sa = dmSocket(a);
        String clientMsgId = UUID.randomUUID().toString();

        sa.send(conv, clientMsgId, "once");
        assertThat(sa.awaitEvent("ACK", WAIT)).isNotNull();
        sa.send(conv, clientMsgId, "once");
        assertThat(sa.awaitEvent("ACK", WAIT)).isNotNull();

        assertThat(pushes("tok-b", "MESSAGE")).hasSize(1);
    }

    @Test
    @DisplayName("Đoạn đầu tin: xuống dòng gộp thành khoảng trắng, tin dài bị cắt ở 100 ký tự kèm '…' và không làm vỡ emoji")
    void previewIsShortAndSafe() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        register(b, "tok-b");
        DmSocket sa = dmSocket(a);

        sendMessage(sa, conv, "line one\n\nline   two");
        sendMessage(sa, conv, "😀".repeat(150));

        await().atMost(WAIT).untilAsserted(() -> assertThat(push.to("tok-b", "MESSAGE")).hasSize(2));
        List<String> previews = push.to("tok-b", "MESSAGE").stream().map(s -> s.data().get("preview")).toList();
        assertThat(previews).contains("line one line two");
        String emoji = previews.stream().filter(p -> p.startsWith("😀")).findFirst().orElseThrow();
        assertThat(emoji.codePointCount(0, emoji.length())).isEqualTo(100);
        assertThat(emoji).endsWith("…");
        assertThat(emoji.substring(0, emoji.length() - 1)).isEqualTo("😀".repeat(99));
    }

    @Test
    @DisplayName("Tin nhắn KHÔNG được ghi vào danh sách Thông báo (chỉ có thông báo đẩy)")
    void messagesAreNotInNotificationList() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        register(b, "tok-b");
        DmSocket sa = dmSocket(a);

        sendMessage(sa, conv, "hello");
        await().atMost(WAIT).untilAsserted(() -> assertThat(push.to("tok-b", "MESSAGE")).hasSize(1));

        var list = api.get("/api/notifications", b.accessToken());
        assertThat(list.status()).isEqualTo(200);
        assertThat(list.<List<Object>>at("$.items")).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from notification", Integer.class)).isZero();
    }

    @Test
    @DisplayName("Người nhận chưa đăng ký mã FCM: gửi tin vẫn bình thường, không có thông báo đẩy nào")
    void noDeviceTokenNoPush() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sa = dmSocket(a);

        sendMessage(sa, conv, "nobody registered");

        awaitPushIdle();
        assertThat(push.all()).isEmpty();
    }

    // ------------------------------------------------------------------ kết bạn

    @Test
    @DisplayName("Lời mời kết bạn: người được mời (offline) nhận FRIEND_REQUEST kèm người gửi; người đang mở app thì không")
    void friendRequestPush() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var c = newVerifiedAccount();
        long convB = openConv(a, b);
        long convC = openConv(a, c);
        register(b, "tok-b");
        register(c, "tok-c");
        wsConnect(c.accessToken());                      // c đang mở app

        assertThat(api.post("/api/conversations/" + convB + "/friend-request", null, a.accessToken()).status()).isEqualTo(200);
        assertThat(api.post("/api/conversations/" + convC + "/friend-request", null, a.accessToken()).status()).isEqualTo(200);

        await().atMost(WAIT).untilAsserted(() -> assertThat(push.to("tok-b", "FRIEND_REQUEST")).hasSize(1));
        Sent sent = push.to("tok-b", "FRIEND_REQUEST").get(0);
        assertThat(sent.data()).containsEntry("conversationId", String.valueOf(convB))
                .containsEntry("userId", String.valueOf(userId(a.email())))
                .containsEntry("userName", "Ten Test");
        assertThat(sent.collapseKey()).isEqualTo("friend-" + convB);
        assertThat(sent.urgent()).isFalse();
        assertThat(pushes("tok-c", "FRIEND_REQUEST")).as("c đang mở app").isEmpty();
        assertThat(push.to("tok-a", "FRIEND_REQUEST")).isEmpty();
    }

    @Test
    @DisplayName("Được chấp nhận kết bạn: chỉ NGƯỜI ĐÃ MỜI nhận FRIEND_ACCEPTED, người vừa bấm chấp nhận thì không; từ chối thì không đẩy gì")
    void friendAcceptedPush() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        register(a, "tok-a");
        register(b, "tok-b");
        api.post("/api/conversations/" + conv + "/friend-request", null, a.accessToken());

        assertThat(api.post("/api/conversations/" + conv + "/friend-request/accept", null, b.accessToken()).status()).isEqualTo(200);

        await().atMost(WAIT).untilAsserted(() -> assertThat(push.to("tok-a", "FRIEND_ACCEPTED")).hasSize(1));
        Sent sent = push.to("tok-a", "FRIEND_ACCEPTED").get(0);
        assertThat(sent.data()).containsEntry("conversationId", String.valueOf(conv))
                .containsEntry("userId", String.valueOf(userId(b.email())));
        assertThat(pushes("tok-b", "FRIEND_ACCEPTED")).as("người vừa bấm chấp nhận").isEmpty();
    }

    @Test
    @DisplayName("Hai người mời nhau cùng lúc (người sau thành bạn ngay): chỉ người mời trước nhận FRIEND_ACCEPTED")
    void mutualRequestPush() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        register(a, "tok-a");
        register(b, "tok-b");
        api.post("/api/conversations/" + conv + "/friend-request", null, a.accessToken());

        assertThat(api.post("/api/conversations/" + conv + "/friend-request", null, b.accessToken()).status()).isEqualTo(200);

        await().atMost(WAIT).untilAsserted(() -> assertThat(push.to("tok-a", "FRIEND_ACCEPTED")).hasSize(1));
        assertThat(pushes("tok-b", "FRIEND_ACCEPTED")).isEmpty();
    }

    @Test
    @DisplayName("Từ chối lời mời không đẩy gì cho người đã mời; người đã tắt thông báo đẩy không nhận lời mời kết bạn")
    void declineAndMutedFriendPush() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        register(a, "tok-a");
        register(b, "tok-b");
        setPushEnabled(b, false);

        api.post("/api/conversations/" + conv + "/friend-request", null, a.accessToken());
        assertThat(pushes("tok-b", "FRIEND_REQUEST")).as("b đã tắt thông báo đẩy").isEmpty();

        api.post("/api/conversations/" + conv + "/friend-request/decline", null, b.accessToken());
        awaitPushIdle();
        assertThat(push.all()).isEmpty();
    }

    // ------------------------------------------------------------------ dọn thông báo cũ

    @Test
    @DisplayName("Dọn thông báo: xóa thông báo cũ hơn 90 ngày (kể cả chưa đọc), giữ thông báo mới hơn")
    void cleanupRemovesOldNotifications() {
        var a = newVerifiedAccount();
        long uid = userId(a.email());
        jdbc.update("insert into notification (user_id, type, created_at) values (?, 'FRIEND_DECLINED', now() - interval '91 days')", uid);
        jdbc.update("insert into notification (user_id, type, created_at, read_at) values (?, 'FRIEND_DECLINED', now() - interval '200 days', now())", uid);
        jdbc.update("insert into notification (user_id, type, created_at) values (?, 'FRIEND_DECLINED', now() - interval '89 days')", uid);
        jdbc.update("insert into notification (user_id, type) values (?, 'FRIEND_DECLINED')", uid);

        cleanup.run();                       // đúng điểm vào mà lịch chạy gọi (phải tự mở giao dịch)

        assertThat(jdbc.queryForObject("select count(*) from notification", Integer.class)).isEqualTo(2);
        assertThat(cleanup.purge()).as("chạy lại không còn gì để xóa").isZero();
        assertThat(api.get("/api/notifications", a.accessToken()).<List<Object>>at("$.items")).hasSize(2);
    }
}

package com.pairup.friend;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.pairup.support.ChatTestBase;
import com.pairup.support.RawStomp;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Kết bạn trong cuộc trò chuyện: gửi lời mời, chấp nhận, từ chối, hủy bạn, hai người bấm cùng lúc, chặn, thông báo và sự kiện WebSocket. */
class FriendTest extends ChatTestBase {

    private static final AtomicInteger SEQ = new AtomicInteger();

    // ------------------------------------------------------------------ hàm hỗ trợ

    private String path(long conv, String tail) {
        return "/api/conversations/" + conv + tail;
    }

    private com.pairup.support.Api.Resp send(Account who, long conv) {
        return api.post(path(conv, "/friend-request"), null, who.accessToken());
    }

    private com.pairup.support.Api.Resp accept(Account who, long conv) {
        return api.post(path(conv, "/friend-request/accept"), null, who.accessToken());
    }

    private com.pairup.support.Api.Resp decline(Account who, long conv) {
        return api.post(path(conv, "/friend-request/decline"), null, who.accessToken());
    }

    private com.pairup.support.Api.Resp unfriend(Account who, long conv) {
        return api.delete(path(conv, "/friend"), who.accessToken());
    }

    /** friendStatus của cuộc trò chuyện theo góc nhìn của {@code who}, đọc từ danh sách (nguồn mà app dùng). */
    private String status(Account who) {
        return api.get("/api/conversations", who.accessToken()).at("$[0].friendStatus");
    }

    private String dbStatus(long conv) {
        return jdbc.queryForObject("select friend_status from conversation where id = ?", String.class, conv);
    }

    private int notifications(Account who, String type) {
        return jdbc.queryForObject("select count(*) from notification where user_id = ? and type = ?", Integer.class,
                userId(who.email()), type);
    }

    private int unresolvedRequests(Account who) {
        return jdbc.queryForObject("select count(*) from notification where user_id = ? and type = 'FRIEND_REQUEST' and resolved_at is null",
                Integer.class, userId(who.email()));
    }

    private int resolvedRequests(Account who) {
        return jdbc.queryForObject("select count(*) from notification where user_id = ? and type = 'FRIEND_REQUEST' and resolved_at is not null",
                Integer.class, userId(who.email()));
    }

    /** Mở kết nối và đăng ký /user/queue/friend, chờ server ghi nhận đăng ký rồi mới trả về. */
    private RawStomp friendSocket(Account who) throws Exception {
        long uid = userId(who.email());
        long before = subscriptionCount(uid, "/user/queue/friend");
        RawStomp ws = wsConnect(who.accessToken());
        ws.subscribe("friend-" + SEQ.incrementAndGet(), "/user/queue/friend");
        awaitSubscribed(uid, "/user/queue/friend", (int) before + 1);
        return ws;
    }

    /** Sự kiện kế tiếp (nội dung JSON), hoặc null nếu quá hạn. */
    private String nextEvent(RawStomp ws) throws InterruptedException {
        var frame = ws.awaitFrame("MESSAGE", WAIT);
        return frame == null ? null : frame.body();
    }

    private static String str(String json, String path) {
        return JsonPath.read(json, path);
    }

    private static boolean none(RawStomp ws) throws InterruptedException {
        return ws.awaitFrame("MESSAGE", Duration.ofMillis(700)) == null;
    }

    // ------------------------------------------------------------------ gửi lời mời

    @Test
    @DisplayName("Gửi lời mời: người gửi thấy REQUEST_SENT, người nhận thấy REQUEST_RECEIVED; CSDL ghi REQUESTED và người gửi; chưa thành bạn")
    void sendCreatesRequest() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        assertThat(status(a)).isEqualTo("NONE");

        var r = send(a, conv);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.friendStatus")).isEqualTo("REQUEST_SENT");
        assertThat(status(a)).isEqualTo("REQUEST_SENT");
        assertThat(status(b)).isEqualTo("REQUEST_RECEIVED");
        var row = jdbc.queryForMap("select friend_status, requested_by, friends_since from conversation where id = ?", conv);
        assertThat(row.get("friend_status")).isEqualTo("REQUESTED");
        assertThat(((Number) row.get("requested_by")).longValue()).isEqualTo(userId(a.email()));
        assertThat(row.get("friends_since")).isNull();
    }

    @Test
    @DisplayName("Người nhận được báo: sự kiện FRIEND_REQUEST kèm thông tin người gửi, và một thông báo FRIEND_REQUEST chưa xử lý; người gửi không nhận gì")
    void requestNotifiesRecipient() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        String aName = jdbc.queryForObject("select display_name from users where email = ?", String.class, a.email());
        try (RawStomp wsA = friendSocket(a); RawStomp wsB = friendSocket(b)) {
            send(a, conv);

            String event = nextEvent(wsB);
            assertThat(event).isNotNull();
            assertThat(str(event, "$.type")).isEqualTo("FRIEND_REQUEST");
            assertThat(JsonPath.<Number>read(event, "$.conversationId").longValue()).isEqualTo(conv);
            assertThat(JsonPath.<Number>read(event, "$.user.id").longValue()).isEqualTo(userId(a.email()));
            assertThat(str(event, "$.user.displayName")).isEqualTo(aName);
            assertThat(none(wsA)).as("người gửi không nhận sự kiện").isTrue();
        }
        assertThat(notifications(b, "FRIEND_REQUEST")).isEqualTo(1);
        assertThat(unresolvedRequests(b)).isEqualTo(1);
        var n = jdbc.queryForMap("select actor_id, conversation_id from notification where user_id = ?", userId(b.email()));
        assertThat(((Number) n.get("actor_id")).longValue()).isEqualTo(userId(a.email()));
        assertThat(((Number) n.get("conversation_id")).longValue()).isEqualTo(conv);
        assertThat(notifications(a, "FRIEND_REQUEST")).isZero();
    }

    @Test
    @DisplayName("Bấm gửi lặp lại: vẫn 200 REQUEST_SENT, KHÔNG thêm lời mời, thông báo hay sự kiện lần hai")
    void repeatedSendIsHarmless() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        try (RawStomp wsB = friendSocket(b)) {
            send(a, conv);
            assertThat(nextEvent(wsB)).isNotNull();

            for (int i = 0; i < 3; i++) {
                assertThat(send(a, conv).<String>at("$.friendStatus")).isEqualTo("REQUEST_SENT");
            }

            assertThat(none(wsB)).as("không có sự kiện thứ hai").isTrue();
        }
        assertThat(notifications(b, "FRIEND_REQUEST")).isEqualTo(1);
    }

    @Test
    @DisplayName("8 lần gửi CÙNG LÚC từ một người: đúng một lời mời, một thông báo (3 vòng lặp để bắt lỗi chạy đua)")
    void concurrentSendsFromSameUser() throws Exception {
        for (int round = 0; round < 3; round++) {
            clearRateLimit("rl:*");                 // mỗi vòng tạo 2 tài khoản mới, mà đăng ký chỉ cho 5 lần mỗi giờ
            var a = newVerifiedAccount();
            var b = newVerifiedAccount();
            long conv = openConv(a, b);
            ExecutorService pool = Executors.newFixedThreadPool(8);
            try {
                List<Callable<Integer>> jobs = new ArrayList<>();
                for (int i = 0; i < 8; i++) {
                    jobs.add(() -> send(a, conv).status());
                }
                for (Future<Integer> f : pool.invokeAll(jobs)) {
                    assertThat(f.get()).isEqualTo(200);
                }
            } finally {
                pool.shutdownNow();
            }

            assertThat(dbStatus(conv)).as("vòng %d", round).isEqualTo("REQUESTED");
            assertThat(notifications(b, "FRIEND_REQUEST")).isEqualTo(1);
        }
    }

    // ------------------------------------------------------------------ chấp nhận

    @Test
    @DisplayName("Chấp nhận: cả hai thành FRIENDS, ghi friends_since, cả hai nhận FRIEND_ACCEPTED, mục lời mời được đóng, mỗi người có thông báo 'đã là bạn'")
    void acceptMakesFriends() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        send(a, conv);
        try (RawStomp wsA = friendSocket(a); RawStomp wsB = friendSocket(b)) {
            var r = accept(b, conv);

            assertThat(r.status()).isEqualTo(200);
            assertThat(r.<String>at("$.friendStatus")).isEqualTo("FRIENDS");
            String toA = nextEvent(wsA);
            String toB = nextEvent(wsB);
            assertThat(toA).isNotNull();
            assertThat(str(toA, "$.type")).isEqualTo("FRIEND_ACCEPTED");
            assertThat(JsonPath.<Number>read(toA, "$.user.id").longValue()).as("A thấy B").isEqualTo(userId(b.email()));
            assertThat(toB).isNotNull();
            assertThat(str(toB, "$.type")).isEqualTo("FRIEND_ACCEPTED");
            assertThat(JsonPath.<Number>read(toB, "$.user.id").longValue()).as("B thấy A").isEqualTo(userId(a.email()));
        }
        assertThat(status(a)).isEqualTo("FRIENDS");
        assertThat(status(b)).isEqualTo("FRIENDS");
        var row = jdbc.queryForMap("select requested_by, friends_since from conversation where id = ?", conv);
        assertThat(row.get("requested_by")).isNull();
        assertThat(row.get("friends_since")).isNotNull();
        assertThat(unresolvedRequests(b)).as("mục lời mời mất nút").isZero();
        assertThat(resolvedRequests(b)).isEqualTo(1);
        assertThat(notifications(a, "FRIEND_ACCEPTED")).isEqualTo(1);
        assertThat(notifications(b, "FRIEND_ACCEPTED")).isEqualTo(1);
    }

    @Test
    @DisplayName("Người nhận hai thiết bị: thiết bị còn lại của người vừa chấp nhận cũng nhận FRIEND_ACCEPTED")
    void acceptReachesOtherDeviceOfAcceptor() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        send(a, conv);
        try (RawStomp phone = friendSocket(b); RawStomp tablet = friendSocket(b)) {
            accept(b, conv);

            assertThat(nextEvent(phone)).isNotNull();
            assertThat(nextEvent(tablet)).isNotNull();
        }
    }

    @Test
    @DisplayName("Chấp nhận khi chưa có lời mời, hoặc lời mời là của chính mình: 409 NO_PENDING_REQUEST và không đổi gì")
    void acceptWithoutPendingRequest() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);

        var none = accept(b, conv);
        assertThat(none.status()).isEqualTo(409);
        assertThat(none.code()).isEqualTo("NO_PENDING_REQUEST");

        send(a, conv);
        var own = accept(a, conv);
        assertThat(own.status()).as("không tự chấp nhận lời mời của mình").isEqualTo(409);
        assertThat(own.code()).isEqualTo("NO_PENDING_REQUEST");
        assertThat(dbStatus(conv)).isEqualTo("REQUESTED");
    }

    @Test
    @DisplayName("Chấp nhận khi đã là bạn (hai thiết bị cùng bấm): vẫn 200 FRIENDS, không ghi thêm thông báo hay sự kiện")
    void acceptWhenAlreadyFriendsIsIdempotent() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        send(a, conv);
        accept(b, conv);
        try (RawStomp wsA = friendSocket(a)) {
            var again = accept(b, conv);

            assertThat(again.status()).isEqualTo(200);
            assertThat(again.<String>at("$.friendStatus")).isEqualTo("FRIENDS");
            assertThat(none(wsA)).isTrue();
        }
        assertThat(notifications(a, "FRIEND_ACCEPTED")).isEqualTo(1);
    }

    // ------------------------------------------------------------------ từ chối

    @Test
    @DisplayName("Từ chối: về NONE ở cả hai phía, người mời nhận FRIEND_DECLINED và thông báo, mục lời mời được đóng, người từ chối không nhận sự kiện")
    void declineReturnsToNone() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        send(a, conv);
        try (RawStomp wsA = friendSocket(a); RawStomp wsB = friendSocket(b)) {
            var r = decline(b, conv);

            assertThat(r.status()).isEqualTo(200);
            assertThat(r.<String>at("$.friendStatus")).isEqualTo("NONE");
            String event = nextEvent(wsA);
            assertThat(event).isNotNull();
            assertThat(str(event, "$.type")).isEqualTo("FRIEND_DECLINED");
            assertThat(JsonPath.<Number>read(event, "$.user.id").longValue()).isEqualTo(userId(b.email()));
            assertThat(none(wsB)).isTrue();
        }
        assertThat(status(a)).isEqualTo("NONE");
        assertThat(status(b)).isEqualTo("NONE");
        assertThat(jdbc.queryForObject("select requested_by from conversation where id = ?", Long.class, conv)).isNull();
        assertThat(notifications(a, "FRIEND_DECLINED")).isEqualTo(1);
        assertThat(unresolvedRequests(b)).isZero();
        assertThat(resolvedRequests(b)).isEqualTo(1);
    }

    @Test
    @DisplayName("Bị từ chối xong gửi lại NGAY (không có thời gian chờ, không giới hạn số lần): lần nào cũng thành lời mời mới")
    void canRequestAgainRightAfterDecline() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);

        for (int i = 1; i <= 4; i++) {
            assertThat(send(a, conv).<String>at("$.friendStatus")).as("lần %d", i).isEqualTo("REQUEST_SENT");
            assertThat(decline(b, conv).<String>at("$.friendStatus")).isEqualTo("NONE");
        }

        assertThat(notifications(b, "FRIEND_REQUEST")).isEqualTo(4);
        assertThat(notifications(a, "FRIEND_DECLINED")).isEqualTo(4);
    }

    @Test
    @DisplayName("Từ chối khi chưa có lời mời của người kia (chưa gửi, lời mời của chính mình, đã là bạn): 409 NO_PENDING_REQUEST")
    void declineWithoutPendingRequest() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);

        assertThat(decline(b, conv).status()).isEqualTo(409);
        send(a, conv);
        var own = decline(a, conv);
        assertThat(own.status()).isEqualTo(409);
        assertThat(own.code()).isEqualTo("NO_PENDING_REQUEST");
        accept(b, conv);
        assertThat(decline(a, conv).status()).as("đã là bạn thì không từ chối được").isEqualTo(409);
        assertThat(dbStatus(conv)).isEqualTo("FRIENDS");
    }

    // ------------------------------------------------------------------ hai bên cùng muốn

    @Test
    @DisplayName("A đã mời, B bấm Kết bạn: thành bạn NGAY, cả hai nhận FRIEND_ACCEPTED, lời mời của B với A được đóng (chỉ còn dòng 'đã là bạn')")
    void bothWantToBeFriends() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        send(a, conv);
        try (RawStomp wsA = friendSocket(a); RawStomp wsB = friendSocket(b)) {
            var r = send(b, conv);

            assertThat(r.<String>at("$.friendStatus")).isEqualTo("FRIENDS");
            assertThat(str(nextEvent(wsA), "$.type")).isEqualTo("FRIEND_ACCEPTED");
            assertThat(str(nextEvent(wsB), "$.type")).isEqualTo("FRIEND_ACCEPTED");
        }
        assertThat(unresolvedRequests(b)).as("lời mời của A với B không còn nút").isZero();
        assertThat(notifications(b, "FRIEND_ACCEPTED")).isEqualTo(1);
        assertThat(notifications(a, "FRIEND_ACCEPTED")).isEqualTo(1);
    }

    @Test
    @DisplayName("A và B bấm Kết bạn CÙNG LÚC (nhiều vòng): luôn kết thúc là FRIENDS, đúng một lời mời được tạo, không lỗi 500")
    void simultaneousRequestsEndAsFriends() throws Exception {
        for (int round = 0; round < 6; round++) {
            clearRateLimit("rl:*");
            var a = newVerifiedAccount();
            var b = newVerifiedAccount();
            long conv = openConv(a, b);
            ExecutorService pool = Executors.newFixedThreadPool(2);
            try {
                Future<Integer> fa = pool.submit(() -> send(a, conv).status());
                Future<Integer> fb = pool.submit(() -> send(b, conv).status());
                assertThat(fa.get()).isEqualTo(200);
                assertThat(fb.get()).isEqualTo(200);
            } finally {
                pool.shutdownNow();
            }

            assertThat(dbStatus(conv)).as("vòng %d", round).isEqualTo("FRIENDS");
            int requests = notifications(a, "FRIEND_REQUEST") + notifications(b, "FRIEND_REQUEST");
            assertThat(requests).as("đúng một lời mời được tạo, bên bấm sau thấy nó và thành bạn").isEqualTo(1);
            assertThat(unresolvedRequests(a) + unresolvedRequests(b)).isZero();
            assertThat(notifications(a, "FRIEND_ACCEPTED")).isEqualTo(1);
            assertThat(notifications(b, "FRIEND_ACCEPTED")).isEqualTo(1);
        }
    }

    // ------------------------------------------------------------------ hủy bạn

    @Test
    @DisplayName("Hủy bạn: về NONE ở cả hai phía; cuộc trò chuyện và tin nhắn vẫn còn, vẫn nhắn được; kết bạn lại được")
    void unfriendKeepsConversation() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        insertMessage(conv, userId(a.email()), "xin chao", 5);
        send(a, conv);
        accept(b, conv);

        var r = unfriend(a, conv);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.friendStatus")).isEqualTo("NONE");
        assertThat(status(b)).isEqualTo("NONE");
        assertThat(jdbc.queryForObject("select friends_since from conversation where id = ?", Object.class, conv)).isNull();
        assertThat(jdbc.queryForObject("select count(*) from conversation", Integer.class)).isEqualTo(1);
        assertThat(api.get(path(conv, "/messages"), b.accessToken()).<List<Object>>at("$.messages")).hasSize(1);
        try (DmSocketHolder sock = new DmSocketHolder(dmSocket(a))) {
            sock.socket.send(conv, "after-unfriend", "van nhan duoc");
            assertThat(sock.socket.awaitEvent("ACK", WAIT)).as("vẫn nhắn tin được khi chưa là bạn").isNotNull();
        }
        assertThat(send(b, conv).<String>at("$.friendStatus")).as("kết bạn lại được").isEqualTo("REQUEST_SENT");
    }

    @Test
    @DisplayName("Hủy bạn khi chưa là bạn: 200, không đổi gì, không xóa lời mời đang chờ")
    void unfriendWhenNotFriends() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);

        assertThat(unfriend(a, conv).<String>at("$.friendStatus")).isEqualTo("NONE");
        send(a, conv);
        assertThat(unfriend(a, conv).<String>at("$.friendStatus")).isEqualTo("REQUEST_SENT");
        assertThat(unfriend(b, conv).<String>at("$.friendStatus")).isEqualTo("REQUEST_RECEIVED");
        assertThat(dbStatus(conv)).isEqualTo("REQUESTED");
    }

    // ------------------------------------------------------------------ chặn

    @Test
    @DisplayName("Đang chặn nhau (một chiều nào cũng tính): không gửi được lời mời (403 BLOCKED), không chấp nhận được; vẫn từ chối được; bỏ chặn thì gửi lại được")
    void blockedPairCannotBecomeFriends() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);

        api.post(path(conv, "/block"), null, b.accessToken());
        var byBlocked = send(a, conv);
        assertThat(byBlocked.status()).isEqualTo(403);
        assertThat(byBlocked.code()).isEqualTo("BLOCKED");
        assertThat(send(b, conv).status()).as("người chặn cũng không gửi được").isEqualTo(403);
        assertThat(dbStatus(conv)).isEqualTo("NONE");

        api.post(path(conv, "/unblock"), null, b.accessToken());
        assertThat(send(a, conv).<String>at("$.friendStatus")).isEqualTo("REQUEST_SENT");

        api.post(path(conv, "/block"), null, a.accessToken());
        var accept = accept(b, conv);
        assertThat(accept.status()).as("đang chặn nhau thì không thành bạn").isEqualTo(403);
        assertThat(accept.code()).isEqualTo("BLOCKED");
        assertThat(decline(b, conv).status()).as("vẫn từ chối được khi bị chặn").isEqualTo(200);
        assertThat(dbStatus(conv)).isEqualTo("NONE");
    }

    @Test
    @DisplayName("Chặn không đổi trạng thái bạn bè: đã là bạn, chặn rồi bỏ chặn thì vẫn là bạn")
    void blockingKeepsFriendStatus() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        send(a, conv);
        accept(b, conv);

        api.post(path(conv, "/block"), null, a.accessToken());
        assertThat(status(a)).isEqualTo("FRIENDS");
        api.post(path(conv, "/unblock"), null, a.accessToken());

        assertThat(status(a)).isEqualTo("FRIENDS");
        assertThat(status(b)).isEqualTo("FRIENDS");
    }

    // ------------------------------------------------------------------ quyền truy cập

    @Test
    @DisplayName("Người ngoài cuộc trò chuyện và cuộc trò chuyện không tồn tại: cả bốn API đều 404 NOT_FOUND, không đổi gì")
    void outsiderGetsNotFound() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var outsider = newVerifiedAccount();
        long conv = openConv(a, b);

        for (long id : new long[] {conv, 999_999L}) {
            assertThat(send(outsider, id).status()).isEqualTo(404);
            assertThat(accept(outsider, id).status()).isEqualTo(404);
            assertThat(decline(outsider, id).status()).isEqualTo(404);
            assertThat(unfriend(outsider, id).status()).isEqualTo(404);
        }
        assertThat(send(outsider, conv).code()).isEqualTo("NOT_FOUND");
        assertThat(dbStatus(conv)).isEqualTo("NONE");
        assertThat(jdbc.queryForObject("select count(*) from notification", Integer.class)).isZero();
    }

    @Test
    @DisplayName("Không có token: cả bốn API đều 401")
    void requiresLogin() {
        assertThat(api.post("/api/conversations/1/friend-request", null).status()).isEqualTo(401);
        assertThat(api.post("/api/conversations/1/friend-request/accept", null).status()).isEqualTo(401);
        assertThat(api.post("/api/conversations/1/friend-request/decline", null).status()).isEqualTo(401);
        assertThat(api.send("DELETE", "/api/conversations/1/friend", null, null, java.util.Map.of()).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Sự kiện kết bạn là riêng tư: người thứ ba đăng ký cùng kênh không nhận gì")
    void eventsArePrivate() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var c = newVerifiedAccount();
        long conv = openConv(a, b);
        try (RawStomp wsC = friendSocket(c); RawStomp wsB = friendSocket(b)) {
            send(a, conv);
            assertThat(nextEvent(wsB)).isNotNull();
            accept(b, conv);

            assertThat(none(wsC)).isTrue();
        }
    }

    @Test
    @DisplayName("Lời mời thấy được trong danh sách cuộc trò chuyện khi người nhận đang offline (không mất vì không nhận được sự kiện)")
    void offlineRecipientSeesRequestInList() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);

        send(a, conv);

        assertThat(status(b)).isEqualTo("REQUEST_RECEIVED");
        assertThat(unresolvedRequests(b)).isEqualTo(1);
    }

    /** Bọc DmSocket để dùng try-with-resources (DmSocket có raw() là kết nối cần đóng). */
    private static final class DmSocketHolder implements AutoCloseable {
        final com.pairup.support.DmSocket socket;

        DmSocketHolder(com.pairup.support.DmSocket socket) {
            this.socket = socket;
        }

        @Override
        public void close() {
            socket.raw().close();
        }
    }
}

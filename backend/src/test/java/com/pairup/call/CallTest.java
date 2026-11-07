package com.pairup.call;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import com.pairup.support.AgoraTokens;
import com.pairup.support.Api;
import com.pairup.support.ChatTestBase;
import com.pairup.support.Json;
import com.pairup.support.RawStomp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Gọi video cho bạn bè: bắt đầu, nhận, từ chối, hủy, kết thúc, hết hạn, bận, hai người gọi nhau cùng lúc, chặn giữa chừng, token vào phòng,
 * sự kiện WebSocket, cuộc gọi lỡ, ghi phút luyện và thông báo đẩy. Mọi test gọi API THẬT qua HTTP; Agora và Firebase là bản giả/ký thật cục bộ
 * (token Agora được ký thật bằng thư viện chính thức rồi giải ra để kiểm).
 */
class CallTest extends ChatTestBase {

    private static final String APP_ID = "0123456789abcdef0123456789abcdef";
    private static final String CERTIFICATE = "fedcba9876543210fedcba9876543210";
    private static final AtomicInteger SEQ = new AtomicInteger();

    // ------------------------------------------------------------------ hàm hỗ trợ

    /** Hai người thành bạn (mở cuộc trò chuyện, a mời, b chấp nhận). Trả mã cuộc trò chuyện. */
    private long friends(Account a, Account b) {
        long conv = openConv(a, b);
        assertThat(api.post("/api/conversations/" + conv + "/friend-request", null, a.accessToken()).status()).isEqualTo(200);
        assertThat(api.post("/api/conversations/" + conv + "/friend-request/accept", null, b.accessToken()).status()).isEqualTo(200);
        return conv;
    }

    private Api.Resp call(Account who, long conv) {
        return api.post("/api/conversations/" + conv + "/call", null, who.accessToken());
    }

    private Api.Resp act(Account who, String callId, String action) {
        return api.post("/api/calls/" + callId + "/" + action, null, who.accessToken());
    }

    private Api.Resp getCall(Account who, String callId) {
        return api.get("/api/calls/" + callId, who.accessToken());
    }

    /** Bắt đầu một cuộc gọi phải thành công (201 RINGING), trả mã cuộc gọi. */
    private String startCall(Account caller, long conv) {
        var r = call(caller, conv);
        assertThat(r.status()).as("bấm gọi: %s", r.body()).isEqualTo(201);
        assertThat(r.<String>at("$.status")).isEqualTo("RINGING");
        return r.at("$.callId");
    }

    private String dbStatus(String callId) {
        return jdbc.queryForObject("select status from direct_call where id = ?", String.class, UUID.fromString(callId));
    }

    private int missedCalls(Account who) {
        return jdbc.queryForObject("select count(*) from notification where user_id = ? and type = 'MISSED_CALL'", Integer.class,
                userId(who.email()));
    }

    /** Tổng số mục cuộc gọi lỡ của MỌI người (để khẳng định không ai, kể cả người gọi, bị ghi nhầm). */
    private int allMissedCalls() {
        return jdbc.queryForObject("select count(*) from notification where type = 'MISSED_CALL'", Integer.class);
    }

    private int callRows() {
        return jdbc.queryForObject("select count(*) from direct_call", Integer.class);
    }

    private int sessionRows() {
        return jdbc.queryForObject("select count(*) from call_session", Integer.class);
    }

    private int practiceRows(Account who) {
        return jdbc.queryForObject("select count(*) from practice_log where user_id = ?", Integer.class, userId(who.email()));
    }

    /** Đẩy hạn đổ chuông về quá khứ (giả lập đã qua 60 giây mà không phải ngủ chờ). */
    private void expireNow(String callId) {
        jdbc.update("update direct_call set expires_at = now() - interval '1 second' where id = ?", UUID.fromString(callId));
    }

    /** Lùi mốc bắt đầu nói chuyện {@code seconds} giây (giả lập đã nói chuyện được từng đó). */
    private void backdateAccepted(String callId, int seconds) {
        jdbc.update("update direct_call set accepted_at = now() - (? * interval '1 second') where id = ?", seconds, UUID.fromString(callId));
    }

    private void register(Account who, String fcmToken) {
        assertThat(api.post("/api/notifications/register-token", Json.of("fcmToken", fcmToken), who.accessToken()).status()).isEqualTo(204);
    }

    private static Instant instant(Api.Resp r, String path) {
        return Instant.parse(r.<String>at(path));
    }

    /** Một kết nối WebSocket đã đăng ký /user/queue/call, có hàm chờ sự kiện theo loại (sự kiện loại khác được giữ lại). */
    private final class CallSocket {
        private final RawStomp ws;
        private final Deque<String> events = new ArrayDeque<>();

        CallSocket(RawStomp ws) {
            this.ws = ws;
        }

        /** Chờ sự kiện loại {@code type} (INVITE, ACCEPTED, ...), trả JSON; null nếu quá hạn. */
        String await(String type, Duration timeout) throws InterruptedException {
            long deadline = System.nanoTime() + timeout.toNanos();
            while (true) {
                for (Iterator<String> it = events.iterator(); it.hasNext(); ) {
                    String e = it.next();
                    if (type.equals(JsonPath.read(e, "$.type"))) {
                        it.remove();
                        return e;
                    }
                }
                long left = deadline - System.nanoTime();
                if (left <= 0) {
                    return null;
                }
                RawStomp.Frame f = ws.awaitFrame("MESSAGE", Duration.ofNanos(left));
                if (f == null) {
                    return null;
                }
                events.add(f.body());
            }
        }

        String await(String type) throws InterruptedException {
            return await(type, WAIT);
        }

        /** Khẳng định KHÔNG có sự kiện loại này trong một khoảng ngắn. */
        boolean none(String type) throws InterruptedException {
            return await(type, QUIET) == null;
        }
    }

    private CallSocket callSocket(Account who) throws Exception {
        long uid = userId(who.email());
        long before = subscriptionCount(uid, "/user/queue/call");
        RawStomp ws = wsConnect(who.accessToken());
        ws.subscribe("call-" + SEQ.incrementAndGet(), "/user/queue/call");
        awaitSubscribed(uid, "/user/queue/call", (int) before + 1);
        return new CallSocket(ws);
    }

    /** Kiểm token Agora bằng cách ký lại (xem AgoraTokens): đúng App ID, App Certificate, phòng, uid, quyền gửi tiếng/hình và hạn 1 giờ. */
    private static void assertValidAgoraToken(String token, String channel, int uid) {
        AgoraTokens.assertSignedFor(token, APP_ID, CERTIFICATE, channel, uid, 3600);
    }

    // ------------------------------------------------------------------ bắt đầu

    @Test
    @DisplayName("Bạn bè bấm gọi: 201 RINGING, hết hạn sau 60 giây, người gọi thấy người kia, CSDL có đúng một dòng RINGING")
    void startCreatesRingingCall() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);

        var r = call(a, conv);

        assertThat(r.status()).isEqualTo(201);
        assertThat(r.<String>at("$.status")).isEqualTo("RINGING");
        assertThat(r.<String>at("$.role")).isEqualTo("CALLER");
        assertThat(((Number) r.at("$.conversationId")).longValue()).isEqualTo(conv);
        assertThat(((Number) r.at("$.peer.id")).longValue()).isEqualTo(userId(b.email()));
        assertThat(Duration.between(instant(r, "$.createdAt"), instant(r, "$.expiresAt")).getSeconds()).isEqualTo(60);
        assertThat(r.<Object>at("$.agora")).isNull();
        assertThat(callRows()).isEqualTo(1);
        var row = jdbc.queryForMap("select caller_id, callee_id, status from direct_call");
        assertThat(((Number) row.get("caller_id")).longValue()).isEqualTo(userId(a.email()));
        assertThat(((Number) row.get("callee_id")).longValue()).isEqualTo(userId(b.email()));
        assertThat(row.get("status")).isEqualTo("RINGING");
    }

    @Test
    @DisplayName("Chưa là bạn thì không gọi được: chưa kết bạn, đã mời chưa đồng ý, đã hủy bạn đều 403 NOT_FRIENDS và không tạo cuộc gọi")
    void notFriendsCannotCall() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);

        var none = call(a, conv);
        assertThat(none.status()).isEqualTo(403);
        assertThat(none.code()).isEqualTo("NOT_FRIENDS");

        api.post("/api/conversations/" + conv + "/friend-request", null, a.accessToken());
        assertThat(call(a, conv).code()).isEqualTo("NOT_FRIENDS");
        assertThat(call(b, conv).code()).isEqualTo("NOT_FRIENDS");

        api.post("/api/conversations/" + conv + "/friend-request/accept", null, b.accessToken());
        assertThat(call(a, conv).status()).isEqualTo(201);
        api.delete("/api/conversations/" + conv + "/friend", a.accessToken());
        // cuộc trước vẫn đang đổ chuông nên tạo cuộc mới sẽ trả lại cuộc đó nếu còn bạn; ở đây đã hủy bạn nên bị từ chối ngay
        assertThat(call(b, conv).code()).isEqualTo("NOT_FRIENDS");
        assertThat(callRows()).isEqualTo(1);
    }

    @Test
    @DisplayName("Đang chặn nhau (bên nào chặn cũng vậy) thì 403 BLOCKED, không tạo cuộc gọi")
    void blockedCannotCall() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        api.post("/api/conversations/" + conv + "/block", null, a.accessToken());

        assertThat(call(a, conv).code()).isEqualTo("BLOCKED");
        assertThat(call(b, conv).code()).isEqualTo("BLOCKED");
        assertThat(call(a, conv).status()).isEqualTo(403);
        assertThat(callRows()).isZero();

        api.post("/api/conversations/" + conv + "/unblock", null, a.accessToken());
        assertThat(call(a, conv).status()).isEqualTo(201);
    }

    @Test
    @DisplayName("Người ngoài cuộc trò chuyện, mã không tồn tại, hoặc chưa đăng nhập: 404 / 401, không lộ gì")
    void accessControl() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var outsider = newVerifiedAccount();
        long conv = friends(a, b);

        assertThat(call(outsider, conv).status()).isEqualTo(404);
        assertThat(call(a, 999999).status()).isEqualTo(404);
        assertThat(api.post("/api/conversations/" + conv + "/call", null).status()).isEqualTo(401);
        assertThat(api.post("/api/calls/" + UUID.randomUUID() + "/accept", null).status()).isEqualTo(401);
        assertThat(api.get("/api/calls/" + UUID.randomUUID()).status()).isEqualTo(401);
        assertThat(callRows()).isZero();

        String callId = startCall(a, conv);
        for (String action : List.of("accept", "reject", "end")) {
            var r = act(outsider, callId, action);
            assertThat(r.status()).as(action).isEqualTo(404);
            assertThat(r.code()).isEqualTo("CALL_NOT_FOUND");
        }
        assertThat(getCall(outsider, callId).status()).isEqualTo(404);
        assertThat(act(a, UUID.randomUUID().toString(), "accept").code()).isEqualTo("CALL_NOT_FOUND");
        assertThat(act(a, "khong-phai-uuid", "accept").status()).isEqualTo(400);
        assertThat(dbStatus(callId)).isEqualTo("RINGING");
    }

    @Test
    @DisplayName("Người được gọi nhận sự kiện INVITE (kèm người gọi và hạn đổ chuông) qua WebSocket; người gọi không nhận gì")
    void inviteReachesCalleeOnly() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        String aName = jdbc.queryForObject("select display_name from users where email = ?", String.class, a.email());
        CallSocket wsA = callSocket(a);
        CallSocket wsB = callSocket(b);

        var r = call(a, conv);

        String invite = wsB.await("INVITE");
        assertThat(invite).isNotNull();
        assertThat(JsonPath.<String>read(invite, "$.callId")).isEqualTo(r.at("$.callId"));
        assertThat(JsonPath.<Number>read(invite, "$.conversationId").longValue()).isEqualTo(conv);
        assertThat(JsonPath.<Number>read(invite, "$.peer.id").longValue()).isEqualTo(userId(a.email()));
        assertThat(JsonPath.<String>read(invite, "$.peer.displayName")).isEqualTo(aName);
        assertThat(JsonPath.<String>read(invite, "$.expiresAt")).isEqualTo(r.<String>at("$.expiresAt"));
        assertThat(wsA.none("INVITE")).isTrue();
    }

    @Test
    @DisplayName("Bấm gọi lặp lại khi cuộc của mình đang đổ chuông: 200 trả lại đúng cuộc đó, không tạo thêm, không đổ chuông lần hai")
    void repeatedStartIsHarmless() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        CallSocket wsB = callSocket(b);
        String first = startCall(a, conv);
        assertThat(wsB.await("INVITE")).isNotNull();

        var again = call(a, conv);

        assertThat(again.status()).isEqualTo(200);
        assertThat(again.<String>at("$.callId")).isEqualTo(first);
        assertThat(again.<String>at("$.status")).isEqualTo("RINGING");
        assertThat(callRows()).isEqualTo(1);
        assertThat(wsB.none("INVITE")).isTrue();
    }

    // ------------------------------------------------------------------ nhận

    @Test
    @DisplayName("Nhận cuộc gọi: ACCEPTED, người nhận có token ký thật cho đúng phòng và uid của mình, người gọi nhận ACCEPTED kèm token của họ (cùng phòng)")
    void acceptGivesBothSidesTokens() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        CallSocket wsA = callSocket(a);
        CallSocket wsB = callSocket(b);
        String callId = startCall(a, conv);

        var r = act(b, callId, "accept");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.status")).isEqualTo("ACCEPTED");
        assertThat(r.<String>at("$.role")).isEqualTo("CALLEE");
        assertThat(r.<String>at("$.agora.appId")).isEqualTo(APP_ID);
        String channel = r.at("$.agora.channel");
        assertThat(channel).isEqualTo(jdbc.queryForObject("select sdk_channel from call_session", String.class));
        assertThat(channel.length()).isLessThanOrEqualTo(64);
        int uidB = ((Number) r.at("$.agora.uid")).intValue();
        assertThat(uidB).isEqualTo((int) userId(b.email()));
        assertValidAgoraToken(r.at("$.agora.token"), channel, uidB);
        assertThat(dbStatus(callId)).isEqualTo("ACCEPTED");
        assertThat(jdbc.queryForObject("select accepted_at is not null from direct_call", Boolean.class)).isTrue();

        String accepted = wsA.await("ACCEPTED");
        assertThat(accepted).isNotNull();
        assertThat(JsonPath.<String>read(accepted, "$.callId")).isEqualTo(callId);
        assertThat(JsonPath.<String>read(accepted, "$.agora.channel")).isEqualTo(channel);
        int uidA = JsonPath.<Number>read(accepted, "$.agora.uid").intValue();
        assertThat(uidA).isEqualTo((int) userId(a.email())).isNotEqualTo(uidB);
        assertValidAgoraToken(JsonPath.read(accepted, "$.agora.token"), channel, uidA);

        // người nhận cũng được báo (để máy khác của họ tắt chuông) nhưng KHÔNG kèm token
        String acceptedB = wsB.await("ACCEPTED");
        assertThat(acceptedB).isNotNull();
        assertThat(JsonPath.<Object>read(acceptedB, "$.agora")).isNull();
    }

    @Test
    @DisplayName("Nhận lặp lại vô hại: vẫn 200 ACCEPTED, chỉ một phòng, token mới vẫn đúng")
    void acceptTwiceIsHarmless() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        String callId = startCall(a, conv);

        var first = act(b, callId, "accept");
        var second = act(b, callId, "accept");

        assertThat(second.status()).isEqualTo(200);
        assertThat(second.<String>at("$.status")).isEqualTo("ACCEPTED");
        assertThat(second.<String>at("$.agora.channel")).isEqualTo(first.<String>at("$.agora.channel"));
        assertValidAgoraToken(second.at("$.agora.token"), second.at("$.agora.channel"), ((Number) second.at("$.agora.uid")).intValue());
        assertThat(sessionRows()).isEqualTo(1);
    }

    @Test
    @DisplayName("Người gọi không nhận hay từ chối được cuộc của chính mình: 403 NOT_CALLEE")
    void callerCannotAnswerOwnCall() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        String callId = startCall(a, conv);

        var accept = act(a, callId, "accept");
        var reject = act(a, callId, "reject");

        assertThat(accept.status()).isEqualTo(403);
        assertThat(accept.code()).isEqualTo("NOT_CALLEE");
        assertThat(reject.status()).isEqualTo(403);
        assertThat(reject.code()).isEqualTo("NOT_CALLEE");
        assertThat(dbStatus(callId)).isEqualTo("RINGING");
    }

    @Test
    @DisplayName("Nhận sau khi hết 60 giây: 409 CALL_EXPIRED, không tạo phòng (kể cả khi lượt quét chưa kịp đánh dấu)")
    void acceptAfterExpiryFails() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        String callId = startCall(a, conv);
        expireNow(callId);

        var r = act(b, callId, "accept");

        assertThat(r.status()).isEqualTo(409);
        assertThat(r.code()).isEqualTo("CALL_EXPIRED");
        assertThat(sessionRows()).isZero();
        assertThat(dbStatus(callId)).isIn("RINGING", "EXPIRED");
    }

    @Test
    @DisplayName("Nhận sau khi người gọi đã hủy: 409 CALL_NOT_RINGING; từ chối sau khi đã nhận cũng vậy")
    void acceptAfterCancelFails() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        String cancelled = startCall(a, conv);
        act(a, cancelled, "end");

        var r = act(b, cancelled, "accept");
        assertThat(r.status()).isEqualTo(409);
        assertThat(r.code()).isEqualTo("CALL_NOT_RINGING");
        assertThat(sessionRows()).isZero();

        String accepted = startCall(a, conv);
        act(b, accepted, "accept");
        var late = act(b, accepted, "reject");
        assertThat(late.status()).isEqualTo(409);
        assertThat(late.code()).isEqualTo("CALL_NOT_RINGING");
        assertThat(dbStatus(accepted)).isEqualTo("ACCEPTED");
    }

    // ------------------------------------------------------------------ từ chối

    @Test
    @DisplayName("Từ chối: REJECTED, người gọi nhận sự kiện REJECTED, KHÔNG ghi cuộc gọi lỡ, gỡ chuông trên máy người nhận đúng một lần; từ chối lặp lại vô hại")
    void rejectNotifiesCallerWithoutMissedCall() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        register(b, "tok-b-reject");
        CallSocket wsA = callSocket(a);
        String callId = startCall(a, conv);

        var r = act(b, callId, "reject");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.status")).isEqualTo("REJECTED");
        assertThat(dbStatus(callId)).isEqualTo("REJECTED");
        String event = wsA.await("REJECTED");
        assertThat(event).isNotNull();
        assertThat(JsonPath.<Number>read(event, "$.peer.id").longValue()).isEqualTo(userId(b.email()));
        assertThat(allMissedCalls()).isZero();
        assertThat(act(b, callId, "reject").status()).isEqualTo(200);
        assertThat(wsA.none("REJECTED")).isTrue();
        awaitPushIdle();
        // máy của người nhận được báo tắt chuông đúng MỘT lần (từ chối lặp lại ở trên không đẩy thêm); người gọi không nhận gì
        assertThat(push.to("tok-b-reject", "CALL_CANCEL")).hasSize(1);
        assertThat(push.to("tok-b-reject", "CALL_CANCEL").get(0).data().get("callId")).isEqualTo(callId);
        // sau khi từ chối, người gọi gọi lại được ngay
        assertThat(call(a, conv).status()).isEqualTo(201);
    }

    // ------------------------------------------------------------------ nhiều máy của người nhận

    @Test
    @DisplayName("Người nhận có hai máy (app tắt): nhận cuộc gọi trên một máy thì CẢ HAI máy được báo tắt chuông, người gọi thì không; nhận lặp lại hay kết thúc không báo thêm")
    void answeringOnOneDeviceStopsRingingOnTheOthers() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        register(a, "tok-a-multi");
        register(b, "tok-b-phone");
        register(b, "tok-b-tablet");
        String callId = startCall(a, conv);
        await().atMost(WAIT).untilAsserted(() -> {
            assertThat(push.to("tok-b-phone", "CALL_INVITE")).hasSize(1);   // cả hai máy đang đổ chuông
            assertThat(push.to("tok-b-tablet", "CALL_INVITE")).hasSize(1);
        });

        assertThat(act(b, callId, "accept").status()).isEqualTo(200);      // nhận trên một máy

        await().atMost(WAIT).untilAsserted(() -> {
            assertThat(push.to("tok-b-phone", "CALL_CANCEL")).hasSize(1);
            assertThat(push.to("tok-b-tablet", "CALL_CANCEL")).hasSize(1);
        });
        assertThat(push.to("tok-b-tablet", "CALL_CANCEL").get(0).data().get("callId")).isEqualTo(callId);
        assertThat(push.to("tok-a-multi", "CALL_CANCEL")).as("người gọi đang gọi, không được gỡ gì").isEmpty();

        assertThat(act(b, callId, "accept").status()).as("nhận lặp lại (máy kia bấm chậm một nhịp) vẫn trả kết quả").isEqualTo(200);
        assertThat(act(a, callId, "end").status()).isEqualTo(200);
        awaitPushIdle();
        assertThat(push.to("tok-b-tablet", "CALL_CANCEL")).as("không đẩy thêm khi nhận lặp lại hay khi kết thúc cuộc gọi").hasSize(1);
        assertThat(push.to("tok-b-phone", "CALL_CANCEL")).hasSize(1);
    }

    @Test
    @DisplayName("Người nhận có hai máy: từ chối trên một máy thì cả hai máy được báo tắt chuông")
    void rejectingOnOneDeviceStopsRingingOnTheOthers() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        register(b, "tok-b-one");
        register(b, "tok-b-two");
        String callId = startCall(a, conv);

        assertThat(act(b, callId, "reject").status()).isEqualTo(200);

        await().atMost(WAIT).untilAsserted(() -> {
            assertThat(push.to("tok-b-one", "CALL_CANCEL")).hasSize(1);
            assertThat(push.to("tok-b-two", "CALL_CANCEL")).hasSize(1);
        });
    }

    // ------------------------------------------------------------------ hủy và kết thúc

    @Test
    @DisplayName("Người gọi hủy khi chưa ai nhận: CANCELLED, người nhận có đúng MỘT mục cuộc gọi lỡ, nhận CANCELLED và lệnh tắt chuông; hủy lặp lại không ghi thêm")
    void callerCancelRecordsMissedCall() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        register(b, "tok-b-cancel");
        CallSocket wsB = callSocket(b);
        String callId = startCall(a, conv);
        assertThat(wsB.await("INVITE")).isNotNull();

        var r = act(a, callId, "end");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.status")).isEqualTo("CANCELLED");
        assertThat(dbStatus(callId)).isEqualTo("CANCELLED");
        assertThat(wsB.await("CANCELLED")).isNotNull();
        assertThat(missedCalls(b)).isEqualTo(1);
        var n = jdbc.queryForMap("select actor_id, conversation_id from notification where type = 'MISSED_CALL'");
        assertThat(((Number) n.get("actor_id")).longValue()).isEqualTo(userId(a.email()));
        assertThat(((Number) n.get("conversation_id")).longValue()).isEqualTo(conv);
        assertThat(missedCalls(a)).isZero();
        await().atMost(WAIT).untilAsserted(() -> assertThat(push.to("tok-b-cancel", "CALL_CANCEL")).hasSize(1));
        assertThat(push.to("tok-b-cancel", "CALL_CANCEL").get(0).data().get("callId")).isEqualTo(callId);

        assertThat(act(a, callId, "end").status()).isEqualTo(200);
        assertThat(missedCalls(b)).isEqualTo(1);
        assertThat(sessionRows()).isZero();
    }

    /** Cờ resolved của các mục cuộc gọi lỡ của {@code who} theo API Thông báo (mới nhất trước): false = app hiện nút "Mời luyện lại". */
    private List<Boolean> missedCallButtons(Account who) {
        var r = api.get("/api/notifications", who.accessToken());
        assertThat(r.status()).isEqualTo(200);
        return r.at("$.items[?(@.type=='MISSED_CALL')].resolved");
    }

    @Test
    @DisplayName("Mời luyện lại: người kia nghe máy thì mục cuộc gọi lỡ được đóng (hết nút), mục vẫn còn trong danh sách")
    void callbackAnsweredClosesMissedCallButton() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        assertThat(act(a, startCall(a, conv), "end").status()).isEqualTo(200);            // a gọi rồi hủy: b lỡ cuộc gọi
        assertThat(missedCallButtons(b)).containsExactly(false);

        String callback = startCall(b, conv);                                             // b bấm "Mời luyện lại"
        assertThat(missedCallButtons(b)).as("mới gọi, chưa ai nghe máy").containsExactly(false);
        assertThat(act(a, callback, "accept").status()).isEqualTo(200);

        assertThat(missedCallButtons(b)).containsExactly(true);
        assertThat(missedCalls(b)).isEqualTo(1);
    }

    @Test
    @DisplayName("Mời luyện lại: người kia từ chối cũng đóng mục cuộc gọi lỡ (hết nút)")
    void callbackRejectedClosesMissedCallButton() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        assertThat(act(a, startCall(a, conv), "end").status()).isEqualTo(200);
        assertThat(missedCallButtons(b)).containsExactly(false);

        String callback = startCall(b, conv);
        assertThat(act(a, callback, "reject").status()).isEqualTo(200);

        assertThat(missedCallButtons(b)).containsExactly(true);
    }

    @Test
    @DisplayName("Lỡ nhiều lần liên tiếp: mọi mục đều còn trong danh sách nhưng chỉ cuộc gọi lỡ MỚI NHẤT còn nút mời gọi lại")
    void onlyNewestMissedCallKeepsButton() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        for (int i = 0; i < 3; i++) {
            assertThat(act(a, startCall(a, conv), "end").status()).isEqualTo(200);
        }

        assertThat(missedCalls(b)).isEqualTo(3);
        assertThat(missedCallButtons(b)).containsExactly(false, true, true);              // mới nhất trước
    }

    @Test
    @DisplayName("Người được gọi bấm 'kết thúc' khi còn đổ chuông bị từ chối (409 NOT_CALLER): họ phải dùng từ chối")
    void calleeCannotCancel() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        String callId = startCall(a, conv);

        var r = act(b, callId, "end");

        assertThat(r.status()).isEqualTo(409);
        assertThat(r.code()).isEqualTo("NOT_CALLER");
        assertThat(dbStatus(callId)).isEqualTo("RINGING");
    }

    @Test
    @DisplayName("Kết thúc cuộc đang gọi: ENDED kèm thời lượng, cả hai nhận ENDED, phút nói chuyện cộng vào mục tiêu của CẢ HAI và hiện đúng người cùng luyện")
    void endRecordsPracticeForBoth() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        CallSocket wsA = callSocket(a);
        CallSocket wsB = callSocket(b);
        String callId = startCall(a, conv);
        act(b, callId, "accept");
        backdateAccepted(callId, 300);

        var r = act(b, callId, "end");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.status")).isEqualTo("ENDED");
        int seconds = ((Number) r.at("$.durationSeconds")).intValue();
        assertThat(seconds).isBetween(300, 310);
        for (CallSocket ws : List.of(wsA, wsB)) {
            String ended = ws.await("ENDED");
            assertThat(ended).isNotNull();
            assertThat(JsonPath.<Number>read(ended, "$.durationSeconds").intValue()).isEqualTo(seconds);
        }
        assertThat(jdbc.queryForObject("select duration_seconds from call_session", Integer.class)).isEqualTo(seconds);
        assertThat(jdbc.queryForObject("select ended_at is not null from call_session", Boolean.class)).isTrue();
        for (var pair : List.of(List.of(a, b), List.of(b, a))) {
            var goal = api.get("/api/goals/today", pair.get(0).accessToken());
            assertThat(goal.status()).isEqualTo(200);
            assertThat(((Number) goal.at("$.doneSeconds")).longValue()).isEqualTo(seconds);
            assertThat(goal.<String>at("$.sessions[0].kind")).isEqualTo("HUMAN");
            assertThat(((Number) goal.at("$.sessions[0].peer.id")).longValue()).isEqualTo(userId(pair.get(1).email()));
            assertThat(((Number) goal.at("$.sessions[0].durationSeconds")).intValue()).isEqualTo(seconds);
        }
        assertThat(missedCalls(a) + missedCalls(b)).isZero();
    }

    @Test
    @DisplayName("Cuộc gọi dưới 30 giây vẫn kết thúc bình thường nhưng KHÔNG tính vào mục tiêu của ai")
    void shortCallDoesNotCount() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        String callId = startCall(a, conv);
        act(b, callId, "accept");

        var r = act(a, callId, "end");

        assertThat(r.<String>at("$.status")).isEqualTo("ENDED");
        assertThat(practiceRows(a)).isZero();
        assertThat(practiceRows(b)).isZero();
        assertThat(((Number) api.get("/api/goals/today", a.accessToken()).at("$.doneSeconds")).longValue()).isZero();
    }

    @Test
    @DisplayName("Hai bên cùng bấm kết thúc một lúc: cả hai 200, chỉ MỘT sự kiện ENDED mỗi bên và phút chỉ ghi một lần mỗi người")
    void simultaneousEndRecordsOnce() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        CallSocket wsA = callSocket(a);
        String callId = startCall(a, conv);
        act(b, callId, "accept");
        backdateAccepted(callId, 120);

        List<Api.Resp> results = race(() -> act(a, callId, "end"), () -> act(b, callId, "end"));

        assertThat(results).allSatisfy(r -> {
            assertThat(r.status()).isEqualTo(200);
            assertThat(r.<String>at("$.status")).isEqualTo("ENDED");
        });
        assertThat(wsA.await("ENDED")).isNotNull();
        assertThat(wsA.none("ENDED")).isTrue();
        assertThat(practiceRows(a)).isEqualTo(1);
        assertThat(practiceRows(b)).isEqualTo(1);
        assertThat(sessionRows()).isEqualTo(1);
    }

    @Test
    @DisplayName("Kết thúc cuộc đã đóng (hết hạn, từ chối): 200 trả lại trạng thái cuối, không ghi thêm gì")
    void endOnClosedCallIsHarmless() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        String rejected = startCall(a, conv);
        act(b, rejected, "reject");

        var r = act(a, rejected, "end");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.status")).isEqualTo("REJECTED");
        assertThat(act(b, rejected, "end").<String>at("$.status")).isEqualTo("REJECTED");
        assertThat(missedCalls(b)).isZero();
    }

    // ------------------------------------------------------------------ bận

    @Test
    @DisplayName("Người được gọi đang ở cuộc gọi khác: 201 BUSY ngay, KHÔNG đổ chuông, không thông báo đẩy, nhưng họ có mục cuộc gọi lỡ")
    void busyCalleeIsNotRung() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var c = newVerifiedAccount();
        long ab = friends(a, b);
        long bc = friends(b, c);
        register(b, "tok-b-busy");
        String bc1 = startCall(c, bc);
        act(b, bc1, "accept");                       // b đang nói chuyện với c
        awaitPushIdle();
        push.clear();                                // bỏ thông báo CALL_INVITE hợp lệ của cuộc gọi đầu (c gọi b)
        CallSocket wsB = callSocket(b);

        var r = call(a, ab);

        assertThat(r.status()).isEqualTo(201);
        assertThat(r.<String>at("$.status")).isEqualTo("BUSY");
        assertThat(wsB.none("INVITE")).isTrue();
        awaitPushIdle();
        assertThat(push.to("tok-b-busy", "CALL_INVITE")).isEmpty();
        assertThat(missedCalls(b)).isEqualTo(1);
        assertThat(dbStatus(r.at("$.callId"))).isEqualTo("BUSY");
        // cuộc BUSY không chắn đường: người gọi không bị coi là bận
        assertThat(call(a, ab).<String>at("$.status")).isEqualTo("BUSY");
    }

    @Test
    @DisplayName("Người được gọi đang có cuộc ĐANG ĐỔ CHUÔNG (chưa nhận) từ người khác cũng tính là bận")
    void ringingCallMakesCalleeBusy() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var c = newVerifiedAccount();
        long ab = friends(a, b);
        long cb = friends(c, b);
        startCall(c, cb);

        var r = call(a, ab);

        assertThat(r.status()).isEqualTo(201);
        assertThat(r.<String>at("$.status")).isEqualTo("BUSY");
    }

    @Test
    @DisplayName("Người gọi đang ở cuộc gọi khác (đổ chuông hoặc đang nói) không gọi thêm được: 409 ALREADY_IN_CALL")
    void busyCallerCannotCallAgain() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var c = newVerifiedAccount();
        long ab = friends(a, b);
        long ac = friends(a, c);
        String first = startCall(a, ab);

        var ringing = call(a, ac);
        assertThat(ringing.status()).isEqualTo(409);
        assertThat(ringing.code()).isEqualTo("ALREADY_IN_CALL");

        act(b, first, "accept");
        var talking = call(a, ac);
        assertThat(talking.status()).isEqualTo(409);
        assertThat(talking.code()).isEqualTo("ALREADY_IN_CALL");
        // cả người nhận cũng không gọi người thứ ba trong lúc đang nói
        assertThat(call(b, friends(b, c)).code()).isEqualTo("ALREADY_IN_CALL");
        assertThat(callRows()).isEqualTo(1);

        act(a, first, "end");
        assertThat(call(a, ac).status()).isEqualTo(201);
    }

    @Test
    @DisplayName("Đang nói chuyện thì cả hai không gọi lại nhau được (409 ALREADY_IN_CALL); kết thúc rồi gọi lại bình thường")
    void cannotCallWhileTalking() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        String callId = startCall(a, conv);
        act(b, callId, "accept");

        assertThat(call(a, conv).code()).isEqualTo("ALREADY_IN_CALL");
        assertThat(call(b, conv).code()).isEqualTo("ALREADY_IN_CALL");

        act(b, callId, "end");
        assertThat(call(b, conv).status()).isEqualTo(201);
    }

    // ------------------------------------------------------------------ gọi nhau cùng lúc

    @Test
    @DisplayName("Hai người gọi nhau (người kia bấm khi cuộc của mình đang đổ chuông): cuộc thứ hai tự NHẬN cuộc đầu, chỉ một dòng, cả hai có token")
    void callingBackAcceptsTheIncomingCall() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        CallSocket wsA = callSocket(a);
        String callId = startCall(a, conv);

        var r = call(b, conv);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.callId")).isEqualTo(callId);
        assertThat(r.<String>at("$.status")).isEqualTo("ACCEPTED");
        assertThat(r.<String>at("$.agora.channel")).isNotBlank();
        assertThat(callRows()).isEqualTo(1);
        String accepted = wsA.await("ACCEPTED");
        assertThat(accepted).isNotNull();
        assertThat(JsonPath.<String>read(accepted, "$.agora.channel")).isEqualTo(r.<String>at("$.agora.channel"));
    }

    @Test
    @DisplayName("Hai người bấm gọi nhau ĐÚNG LÚC: luôn còn đúng một cuộc, đã ACCEPTED (một bên tạo, bên kia nhận)")
    void simultaneousCallsMergeIntoOne() throws Exception {
        for (int round = 0; round < 6; round++) {
            var a = newVerifiedAccount();
            var b = newVerifiedAccount();
            long conv = friends(a, b);
            int before = callRows();

            List<Api.Resp> results = race(() -> call(a, conv), () -> call(b, conv));

            assertThat(results).extracting(Api.Resp::status).containsExactlyInAnyOrder(200, 201);
            assertThat(callRows() - before).as("vòng %d", round).isEqualTo(1);
            assertThat(jdbc.queryForObject("select status from direct_call where conversation_id = ?", String.class, conv)).isEqualTo("ACCEPTED");
            act(a, results.get(0).at("$.callId"), "end");
            clearRateLimit("rl:*");
        }
    }

    @Test
    @DisplayName("Hai người cùng gọi một người thứ ba ĐÚNG LÚC: đúng một cuộc đổ chuông, cuộc kia là BUSY (không đổ chuông hai cuộc)")
    void twoCallersOneCalleeOnlyOneRings() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var c = newVerifiedAccount();
        long ac = friends(a, c);
        long bc = friends(b, c);

        List<Api.Resp> results = race(() -> call(a, ac), () -> call(b, bc));

        assertThat(results).extracting(r -> r.<String>at("$.status")).containsExactlyInAnyOrder("RINGING", "BUSY");
        assertThat(jdbc.queryForObject("select count(*) from direct_call where status = 'RINGING'", Integer.class)).isEqualTo(1);
    }

    // ------------------------------------------------------------------ đua giữa nhận, từ chối, hủy

    @Test
    @DisplayName("Hai máy của người nhận cùng bấm Nhận một lúc: chỉ MỘT phòng, cả hai đều thấy ACCEPTED")
    void concurrentAcceptCreatesOneSession() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        String callId = startCall(a, conv);

        List<Api.Resp> results = race(() -> act(b, callId, "accept"), () -> act(b, callId, "accept"));

        assertThat(results).allSatisfy(r -> {
            assertThat(r.status()).isEqualTo(200);
            assertThat(r.<String>at("$.status")).isEqualTo("ACCEPTED");
        });
        assertThat(sessionRows()).isEqualTo(1);
        assertThat(results.get(0).<String>at("$.agora.channel")).isEqualTo(results.get(1).<String>at("$.agora.channel"));
    }

    @Test
    @DisplayName("Nhận và từ chối cùng lúc: đúng một bên thắng (một 200, một 409), trạng thái cuối khớp với bên thắng")
    void acceptAndRejectRace() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        for (int round = 0; round < 8; round++) {
            String callId = startCall(a, conv);

            List<Api.Resp> results = race(() -> act(b, callId, "accept"), () -> act(b, callId, "reject"));

            assertThat(results).extracting(Api.Resp::status).containsExactlyInAnyOrder(200, 409);
            String status = dbStatus(callId);
            assertThat(status).isIn("ACCEPTED", "REJECTED");
            assertThat(results.stream().filter(r -> r.status() == 200).findFirst().orElseThrow().<String>at("$.status")).isEqualTo(status);
            if ("ACCEPTED".equals(status)) {
                act(a, callId, "end");
            }
        }
        assertThat(allMissedCalls()).isZero();
    }

    @Test
    @DisplayName("Nhận và người gọi hủy cùng lúc: hoặc hủy trước (accept 409, một cuộc gọi lỡ) hoặc nhận trước rồi bị kết thúc ngay (không cuộc gọi lỡ); không bao giờ cả hai")
    void acceptAndCancelRace() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        for (int round = 0; round < 8; round++) {
            String callId = startCall(a, conv);
            int missedBefore = missedCalls(b);
            int sessionsBefore = sessionRows();

            List<Api.Resp> results = race(() -> act(b, callId, "accept"), () -> act(a, callId, "end"));

            String status = dbStatus(callId);
            assertThat(status).isIn("CANCELLED", "ENDED");
            if ("CANCELLED".equals(status)) {
                assertThat(results.get(0).status()).as("accept sau hủy").isEqualTo(409);
                assertThat(missedCalls(b) - missedBefore).isEqualTo(1);
                assertThat(sessionRows() - sessionsBefore).isZero();
            } else {
                assertThat(results.get(0).status()).as("accept trước hủy").isEqualTo(200);
                assertThat(missedCalls(b) - missedBefore).isZero();
                assertThat(sessionRows() - sessionsBefore).isEqualTo(1);
            }
            assertThat(call(a, conv).status()).as("sau đó gọi lại được").isEqualTo(201);
            act(a, jdbc.queryForObject("select id::text from direct_call where status = 'RINGING'", String.class), "end");
        }
    }

    // ------------------------------------------------------------------ hết hạn và việc nền

    @Test
    @DisplayName("Quá 60 giây không ai nhận: lượt quét đóng cuộc gọi EXPIRED, người nhận có ĐÚNG MỘT cuộc gọi lỡ, cả hai nhận EXPIRED, máy ở nền được lệnh tắt chuông")
    void sweeperExpiresRingingCalls() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        register(b, "tok-b-expire");
        CallSocket wsA = callSocket(a);
        CallSocket wsB = callSocket(b);
        String callId = startCall(a, conv);
        assertThat(wsB.await("INVITE")).isNotNull();

        expireNow(callId);

        await().atMost(Duration.ofSeconds(8)).untilAsserted(() -> assertThat(dbStatus(callId)).isEqualTo("EXPIRED"));
        assertThat(wsA.await("EXPIRED")).isNotNull();
        assertThat(wsB.await("EXPIRED")).isNotNull();
        await().atMost(WAIT).untilAsserted(() -> assertThat(push.to("tok-b-expire", "CALL_CANCEL")).hasSize(1));
        Thread.sleep(2500);                                    // thêm vài lượt quét nữa: không được ghi hay đẩy lần hai
        assertThat(missedCalls(b)).isEqualTo(1);
        assertThat(missedCalls(a)).isZero();
        assertThat(wsA.none("EXPIRED")).isTrue();
        assertThat(push.to("tok-b-expire", "CALL_CANCEL")).hasSize(1);
        // hết hạn rồi thì gọi lại được ngay
        assertThat(call(a, conv).status()).isEqualTo(201);
    }

    @Test
    @DisplayName("Cuộc đổ chuông đã quá hạn nhưng chưa kịp quét không chắn đường: gọi lại được ngay và cuộc cũ được đóng EXPIRED kèm cuộc gọi lỡ")
    void staleRingingDoesNotBlockNewCall() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        String old = startCall(a, conv);
        expireNow(old);

        var r = call(a, conv);

        assertThat(r.status()).isEqualTo(201);
        assertThat(r.<String>at("$.callId")).isNotEqualTo(old);
        assertThat(dbStatus(old)).isEqualTo("EXPIRED");
        assertThat(missedCalls(b)).isEqualTo(1);
    }

    @Test
    @DisplayName("Cuộc ĐANG GỌI quá lâu (máy sập, không ai bấm kết thúc) bị server kết thúc; KHÔNG ghi phút luyện vì không biết đã nói bao lâu, và hai người hết bận")
    void sweeperEndsStaleCalls() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        CallSocket wsA = callSocket(a);
        String callId = startCall(a, conv);
        act(b, callId, "accept");
        backdateAccepted(callId, 3 * 3600);

        await().atMost(Duration.ofSeconds(8)).untilAsserted(() -> assertThat(dbStatus(callId)).isEqualTo("ENDED"));

        String ended = wsA.await("ENDED");
        assertThat(ended).isNotNull();
        assertThat(JsonPath.<Object>read(ended, "$.durationSeconds")).isNull();
        assertThat(practiceRows(a)).isZero();
        assertThat(practiceRows(b)).isZero();
        assertThat(jdbc.queryForObject("select duration_seconds from call_session", Integer.class)).isZero();
        assertThat(call(b, conv).status()).isEqualTo(201);
    }

    @Test
    @DisplayName("Cuộc đang gọi chưa quá lâu thì lượt quét KHÔNG đụng tới")
    void sweeperLeavesActiveCallsAlone() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        String callId = startCall(a, conv);
        act(b, callId, "accept");
        backdateAccepted(callId, 3600);

        Thread.sleep(2500);

        assertThat(dbStatus(callId)).isEqualTo("ACCEPTED");
    }

    // ------------------------------------------------------------------ chặn giữa chừng

    @Test
    @DisplayName("Chặn khi đang đổ chuông: cuộc gọi bị hủy (CANCELLED), người bị chặn không còn thấy chuông, KHÔNG có cuộc gọi lỡ; hai bên hết bận")
    void blockWhileRingingCancelsCall() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        register(b, "tok-b-block");
        CallSocket wsB = callSocket(b);
        String callId = startCall(a, conv);
        assertThat(wsB.await("INVITE")).isNotNull();

        var block = api.post("/api/conversations/" + conv + "/block", null, b.accessToken());

        assertThat(block.status()).isIn(200, 204);
        assertThat(dbStatus(callId)).isEqualTo("CANCELLED");
        assertThat(wsB.await("CANCELLED")).isNotNull();
        await().atMost(WAIT).untilAsserted(() -> assertThat(push.to("tok-b-block", "CALL_CANCEL")).hasSize(1));
        assertThat(missedCalls(b)).isZero();
        assertThat(sessionRows()).isZero();
        api.post("/api/conversations/" + conv + "/unblock", null, b.accessToken());
        assertThat(call(a, conv).status()).isEqualTo(201);
    }

    @Test
    @DisplayName("Chặn khi đang nói chuyện: cuộc gọi kết thúc (ENDED), phút đã nói vẫn được tính, người kia nhận ENDED")
    void blockWhileTalkingEndsCall() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        CallSocket wsB = callSocket(b);
        String callId = startCall(a, conv);
        act(b, callId, "accept");
        backdateAccepted(callId, 200);

        api.post("/api/conversations/" + conv + "/block", null, a.accessToken());

        assertThat(dbStatus(callId)).isEqualTo("ENDED");
        String ended = wsB.await("ENDED");
        assertThat(ended).isNotNull();
        assertThat(JsonPath.<Number>read(ended, "$.durationSeconds").intValue()).isBetween(200, 210);
        assertThat(practiceRows(a)).isEqualTo(1);
        assertThat(practiceRows(b)).isEqualTo(1);
        assertThat(act(b, callId, "end").<String>at("$.status")).isEqualTo("ENDED");
    }

    @Test
    @DisplayName("Chặn khi KHÔNG có cuộc gọi nào: không có gì thay đổi, không lỗi")
    void blockWithoutCallIsHarmless() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);

        var r = api.post("/api/conversations/" + conv + "/block", null, a.accessToken());

        assertThat(r.status()).isIn(200, 204);
        assertThat(callRows()).isZero();
    }

    // ------------------------------------------------------------------ hỏi lại trạng thái, token mới

    @Test
    @DisplayName("Hỏi lại trạng thái: đang đổ chuông không có token; đang gọi có token MỚI cho đúng người hỏi; đã quá hạn báo EXPIRED ngay")
    void getReportsStateAndRenewsToken() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        String callId = startCall(a, conv);

        var ringing = getCall(b, callId);
        assertThat(ringing.status()).isEqualTo(200);
        assertThat(ringing.<String>at("$.status")).isEqualTo("RINGING");
        assertThat(ringing.<String>at("$.role")).isEqualTo("CALLEE");
        assertThat(ringing.<Object>at("$.agora")).isNull();

        act(b, callId, "accept");
        var talkingA = getCall(a, callId);
        var talkingB = getCall(b, callId);
        assertThat(talkingA.<String>at("$.status")).isEqualTo("ACCEPTED");
        String channel = talkingA.at("$.agora.channel");
        assertThat(talkingB.<String>at("$.agora.channel")).isEqualTo(channel);
        assertValidAgoraToken(talkingA.at("$.agora.token"), channel, (int) userId(a.email()));
        assertValidAgoraToken(talkingB.at("$.agora.token"), channel, (int) userId(b.email()));
        assertThat(talkingA.<String>at("$.agora.token")).isNotEqualTo(talkingB.<String>at("$.agora.token"));

        act(a, callId, "end");
        var done = getCall(a, callId);
        assertThat(done.<String>at("$.status")).isEqualTo("ENDED");
        assertThat(done.<Object>at("$.agora")).isNull();

        String other = startCall(a, conv);
        expireNow(other);
        assertThat(getCall(b, other).<String>at("$.status")).isEqualTo("EXPIRED");
    }

    // ------------------------------------------------------------------ thông báo đẩy

    @Test
    @DisplayName("Thông báo đẩy CALL_INVITE: đi tới MỌI máy của người nhận (một lần gửi), ưu tiên cao, hạn không quá 60 giây, đủ dữ liệu để dựng màn cuộc gọi đến; người gọi không nhận")
    void inviteIsPushedToCalleeDevices() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        register(b, "tok-b-1");
        register(b, "tok-b-2");
        register(a, "tok-a-1");
        String aName = jdbc.queryForObject("select display_name from users where email = ?", String.class, a.email());

        String callId = startCall(a, conv);

        await().atMost(WAIT).untilAsserted(() -> assertThat(push.to("tok-b-1", "CALL_INVITE")).hasSize(1));
        var sent = push.to("tok-b-1", "CALL_INVITE").get(0);
        assertThat(sent.tokens()).containsExactlyInAnyOrder("tok-b-1", "tok-b-2");
        assertThat(sent.urgent()).isTrue();
        assertThat(sent.ttl()).isLessThanOrEqualTo(Duration.ofSeconds(60)).isGreaterThan(Duration.ofSeconds(50));
        assertThat(sent.data()).containsEntry("callId", callId).containsEntry("conversationId", String.valueOf(conv))
                .containsEntry("callerId", String.valueOf(userId(a.email()))).containsEntry("callerName", aName).containsKey("expiresAt")
                .containsKey("callerAvatar");
        awaitPushIdle();
        assertThat(push.to("tok-a-1", "CALL_INVITE")).isEmpty();
    }

    @Test
    @DisplayName("Mã thiết bị mà Firebase báo đã chết bị xóa khỏi CSDL; mã còn sống được giữ")
    void deadTokensAreRemoved() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        register(b, "tok-b-alive");
        register(b, "tok-b-dead");
        push.markDead("tok-b-dead");

        startCall(a, conv);

        await().atMost(WAIT).untilAsserted(() -> assertThat(jdbc.queryForList("select fcm_token from device_token where user_id = ?",
                String.class, userId(b.email()))).containsExactly("tok-b-alive"));
    }

    @Test
    @DisplayName("Người nhận chưa đăng ký mã thiết bị nào: cuộc gọi vẫn tạo bình thường, không có thông báo đẩy, không lỗi")
    void noDeviceTokensIsFine() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);

        assertThat(call(a, conv).status()).isEqualTo(201);

        awaitPushIdle();
        assertThat(push.all()).isEmpty();
    }

    // ------------------------------------------------------------------ mic, camera trong cuộc gọi

    private Api.Resp media(Account who, String callId, String json) {
        return api.put("/api/calls/" + callId + "/status", json, who.accessToken());
    }

    private String acceptedCall(Account caller, Account callee, long conv) {
        String callId = startCall(caller, conv);
        assertThat(act(callee, callId, "accept").status()).isEqualTo(200);
        return callId;
    }

    @Test
    @DisplayName("Báo mic/camera trong cuộc gọi: 204, người kia nhận PEER_MEDIA kèm trạng thái đầy đủ (báo từng phần được) trên MỌI máy của họ, người báo không nhận lại, mở lại app đọc được peerMic và peerCamera")
    void mediaStatusReachesPeer() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        CallSocket wsA = callSocket(a);
        CallSocket wsB = callSocket(b);
        CallSocket wsB2 = callSocket(b);                 // người nhận có hai máy đang mở
        String callId = acceptedCall(a, b, conv);
        assertThat(getCall(a, callId).<Object>at("$.peerMic")).as("chưa ai báo").isNull();
        assertThat(getCall(b, callId).<Object>at("$.peerCamera")).isNull();

        assertThat(media(a, callId, Json.of("mic", false)).status()).isEqualTo(204);

        String first = wsB.await("PEER_MEDIA");
        assertThat(first).isNotNull();
        assertThat(JsonPath.<Boolean>read(first, "$.mic")).isFalse();
        assertThat(JsonPath.<Object>read(first, "$.camera")).as("camera chưa báo").isNull();
        assertThat(JsonPath.<String>read(first, "$.callId")).isEqualTo(callId);
        assertThat(JsonPath.<Number>read(first, "$.peer.id").longValue()).isEqualTo(userId(a.email()));
        assertThat(wsB2.await("PEER_MEDIA")).as("máy thứ hai của người nhận cũng được báo").isNotNull();

        assertThat(media(a, callId, Json.of("camera", true)).status()).isEqualTo(204);
        String second = wsB.await("PEER_MEDIA");
        assertThat(JsonPath.<Boolean>read(second, "$.mic")).as("mic giữ nguyên khi chỉ báo camera").isFalse();
        assertThat(JsonPath.<Boolean>read(second, "$.camera")).isTrue();
        assertThat(wsA.none("PEER_MEDIA")).as("người báo không nhận lại").isTrue();

        assertThat(getCall(b, callId).<Boolean>at("$.peerMic")).isFalse();
        assertThat(getCall(b, callId).<Boolean>at("$.peerCamera")).isTrue();
        assertThat(getCall(a, callId).<Object>at("$.peerMic")).as("b chưa báo").isNull();

        assertThat(media(b, callId, Json.of("mic", true, "camera", false)).status()).isEqualTo(204);
        String third = wsA.await("PEER_MEDIA");
        assertThat(JsonPath.<Boolean>read(third, "$.mic")).isTrue();
        assertThat(JsonPath.<Boolean>read(third, "$.camera")).isFalse();
        assertThat(JsonPath.<Number>read(third, "$.peer.id").longValue()).isEqualTo(userId(b.email()));
        assertThat(getCall(a, callId).<Boolean>at("$.peerMic")).isTrue();
        assertThat(getCall(a, callId).<Boolean>at("$.peerCamera")).isFalse();
    }

    @Test
    @DisplayName("Báo mic/camera sai: không gửi trường nào 400, cuộc còn đổ chuông hoặc đã kết thúc 409 CALL_NOT_ACCEPTED, người ngoài và cuộc gọi không có 404, chưa đăng nhập 401; không ai nhận PEER_MEDIA")
    void mediaStatusValidation() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var stranger = newVerifiedAccount();
        long conv = friends(a, b);
        CallSocket wsB = callSocket(b);
        String callId = startCall(a, conv);

        var ringing = media(a, callId, Json.of("mic", false));
        assertThat(ringing.status()).isEqualTo(409);
        assertThat(ringing.code()).isEqualTo("CALL_NOT_ACCEPTED");

        assertThat(act(b, callId, "accept").status()).isEqualTo(200);
        var empty = media(a, callId, "{}");
        assertThat(empty.status()).isEqualTo(400);
        assertThat(empty.code()).isEqualTo("VALIDATION_ERROR");
        var outsider = media(stranger, callId, Json.of("mic", false));
        assertThat(outsider.status()).isEqualTo(404);
        assertThat(outsider.code()).isEqualTo("CALL_NOT_FOUND");
        assertThat(media(a, UUID.randomUUID().toString(), Json.of("mic", false)).status()).isEqualTo(404);
        assertThat(api.put("/api/calls/" + callId + "/status", Json.of("mic", false), null).status()).isEqualTo(401);

        assertThat(act(a, callId, "end").status()).isEqualTo(200);
        var ended = media(a, callId, Json.of("mic", false));
        assertThat(ended.status()).isEqualTo(409);
        assertThat(ended.code()).isEqualTo("CALL_NOT_ACCEPTED");
        assertThat(wsB.none("PEER_MEDIA")).isTrue();
    }

    @Test
    @DisplayName("Trạng thái mic/camera thuộc về TỪNG cuộc gọi: cuộc gọi sau giữa hai người đó bắt đầu lại từ chưa báo")
    void mediaStatusIsPerCall() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        String first = acceptedCall(a, b, conv);
        assertThat(media(a, first, Json.of("mic", false, "camera", false)).status()).isEqualTo(204);
        assertThat(act(a, first, "end").status()).isEqualTo(200);

        String second = acceptedCall(b, a, conv);

        assertThat(getCall(a, second).<Object>at("$.peerMic")).isNull();
        assertThat(getCall(b, second).<Object>at("$.peerMic")).isNull();
        assertThat(getCall(a, second).<Object>at("$.peerCamera")).isNull();
    }

    // ------------------------------------------------------------------ hỗ trợ chạy song song

    /** Chạy hai việc ĐÚNG LÚC (cùng vạch xuất phát) và trả kết quả theo thứ tự truyền vào. */
    @SafeVarargs
    private static <T> List<T> race(Callable<T>... tasks) {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.length);
        try {
            CountDownLatch ready = new CountDownLatch(tasks.length);
            CountDownLatch go = new CountDownLatch(1);
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return task.call();
                }));
            }
            ready.await();
            go.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> f : futures) {
                results.add(f.get());
            }
            return results;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        } finally {
            pool.shutdownNow();
        }
    }
}

package com.pairup.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import com.pairup.match.service.MatchMaker;
import com.pairup.support.AgoraTokens;
import com.pairup.support.Api;
import com.pairup.support.ChatTestBase;
import com.pairup.support.DmSocket;
import com.pairup.support.Json;
import com.pairup.support.RawStomp;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Luyện với người (ghép cặp): vào và ra hàng đợi, ghép tức thì, bộ lọc trình độ hai chiều, chủ đề (ưu tiên và nới), chặn, không ghép lại người cũ,
 * "bận" với cuộc gọi bạn bè, kết thúc, Next, ghi phút luyện, rớt mạng, dọn người chờ mất kết nối, cài đặt bộ lọc và chạy đua nhiều người cùng bấm.
 * Mọi test gọi API THẬT qua HTTP và nhận sự kiện THẬT qua WebSocket; token Agora được ký thật rồi kiểm bằng cách ký lại.
 *
 * Ghi chú cấu hình test (xem IntegrationTest): quét mỗi 1 giây, nới chủ đề sau 3 giây, người chờ mất kết nối 6 giây thì bị rút, người trong buổi mất kết nối
 * 3 giây thì buổi kết thúc. Vì vậy MỌI người trong test phải có kết nối WebSocket ({@link #online}) nếu test kéo dài quá vài giây.
 */
class MatchTest extends ChatTestBase {

    private static final String APP_ID = "0123456789abcdef0123456789abcdef";
    private static final String CERTIFICATE = "fedcba9876543210fedcba9876543210";
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired private MatchMaker maker;

    // ------------------------------------------------------------------ hàm hỗ trợ

    private Api.Resp join(Account who) {
        return api.post("/api/match/join", null, who.accessToken());
    }

    private Api.Resp leave(Account who) {
        return api.post("/api/match/leave", null, who.accessToken());
    }

    private Api.Resp current(Account who) {
        return api.get("/api/match/current", who.accessToken());
    }

    private Api.Resp end(Account who, String sessionId) {
        return api.post("/api/match/sessions/" + sessionId + "/end", null, who.accessToken());
    }

    private Api.Resp next(Account who, String sessionId) {
        return api.post("/api/match/sessions/" + sessionId + "/next", null, who.accessToken());
    }

    private Api.Resp prefs(Account who, Object... keyValues) {
        return api.put("/api/match/preferences", Json.of(keyValues), who.accessToken());
    }

    private void level(Account who, String level) {
        jdbc.update("update users set level = ? where email = ?", level, who.email());
    }

    private Account account(String level) {
        clearRateLimit("rl:*");                 // đăng ký chỉ cho 5 lần mỗi giờ, mà mỗi test tạo nhiều tài khoản
        Account a = newVerifiedAccount();
        level(a, level);
        return a;
    }

    /** Kết nối WebSocket (đủ để server coi là "online"), tự đóng sau test. */
    private void online(Account... who) throws Exception {
        for (Account a : who) {
            wsConnect(a.accessToken());
        }
    }

    private String status(Api.Resp r) {
        return r.at("$.status");
    }

    private String sessionOf(Api.Resp r) {
        return r.at("$.session.sessionId");
    }

    private int queueRows() {
        return jdbc.queryForObject("select count(*) from match_queue", Integer.class);
    }

    private int sessionRows() {
        return jdbc.queryForObject("select count(*) from match_session", Integer.class);
    }

    private String dbStatus(String sessionId) {
        return jdbc.queryForObject("select status from match_session where id = ?", String.class, UUID.fromString(sessionId));
    }

    private String dbReason(String sessionId) {
        return jdbc.queryForObject("select end_reason from match_session where id = ?", String.class, UUID.fromString(sessionId));
    }

    /** Hai người thành một cặp đang luyện (a vào trước, b vào sau). Trả mã buổi. Cả hai phải đã online. */
    private String pairUp(Account a, Account b) {
        assertThat(status(join(a))).isEqualTo("WAITING");
        var r = join(b);
        assertThat(status(r)).as("b bấm tìm: %s", r.body()).isEqualTo("MATCHED");
        return sessionOf(r);
    }

    /** Hai người thành bạn (để thử "bận" với cuộc gọi bạn bè). */
    private long friends(Account a, Account b) {
        long conv = openConv(a, b);
        assertThat(api.post("/api/conversations/" + conv + "/friend-request", null, a.accessToken()).status()).isEqualTo(200);
        assertThat(api.post("/api/conversations/" + conv + "/friend-request/accept", null, b.accessToken()).status()).isEqualTo(200);
        return conv;
    }

    private static void assertValidAgoraToken(String token, String channel, int uid) {
        AgoraTokens.assertSignedFor(token, APP_ID, CERTIFICATE, channel, uid, 3600);
    }

    /** Một kết nối WebSocket đã đăng ký /user/queue/match và /user/queue/session, có hàm chờ sự kiện theo loại (loại khác được giữ lại). */
    private final class MatchSocket {
        private final RawStomp ws;
        private final Deque<String> events = new ArrayDeque<>();

        MatchSocket(RawStomp ws) {
            this.ws = ws;
        }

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

        boolean none(String type) throws InterruptedException {
            return await(type, QUIET) == null;
        }
    }

    private MatchSocket socket(Account who) throws Exception {
        long uid = userId(who.email());
        long m = subscriptionCount(uid, "/user/queue/match");
        long s = subscriptionCount(uid, "/user/queue/session");
        RawStomp ws = wsConnect(who.accessToken());
        int n = SEQ.incrementAndGet();
        ws.subscribe("match-" + n, "/user/queue/match");
        ws.subscribe("session-" + n, "/user/queue/session");
        await().atMost(WAIT).until(() -> subscriptionCount(uid, "/user/queue/match") == m + 1
                && subscriptionCount(uid, "/user/queue/session") == s + 1);
        return new MatchSocket(ws);
    }

    // ------------------------------------------------------------------ hàng đợi

    @Test
    @DisplayName("Vào hàng đợi một mình: WAITING kèm waitingSince, current cũng WAITING, hủy thì IDLE, hủy lần nữa vẫn 200 IDLE")
    void joinAloneThenLeave() throws Exception {
        var a = account("B1");
        online(a);

        var j = join(a);
        assertThat(j.status()).isEqualTo(200);
        assertThat(status(j)).isEqualTo("WAITING");
        assertThat(j.<Object>at("$.waitingSince")).isNotNull();
        assertThat(j.<Object>at("$.session")).isNull();
        assertThat(queueRows()).isEqualTo(1);
        var row = jdbc.queryForMap("select level_group, match_same, match_lower, match_higher from match_queue");
        assertThat(((Number) row.get("level_group")).intValue()).isEqualTo(2);
        assertThat(row.get("match_same")).isEqualTo(true);
        assertThat(row.get("match_lower")).isEqualTo(false);

        assertThat(status(current(a))).isEqualTo("WAITING");
        var l = leave(a);
        assertThat(l.status()).isEqualTo(200);
        assertThat(status(l)).isEqualTo("IDLE");
        assertThat(queueRows()).isZero();
        assertThat(status(leave(a))).isEqualTo("IDLE");
        assertThat(status(current(a))).isEqualTo("IDLE");
    }

    @Test
    @DisplayName("Bấm tìm hai lần: vẫn đúng một dòng trong hàng đợi và vẫn WAITING")
    void joinTwiceIsHarmless() throws Exception {
        var a = account("B1");
        online(a);
        assertThat(status(join(a))).isEqualTo("WAITING");
        assertThat(status(join(a))).isEqualTo("WAITING");
        assertThat(queueRows()).isEqualTo(1);
    }

    @Test
    @DisplayName("Chưa đăng nhập thì 401 ở mọi API ghép cặp")
    void requiresAuth() {
        assertThat(api.post("/api/match/join", null).status()).isEqualTo(401);
        assertThat(api.post("/api/match/leave", null).status()).isEqualTo(401);
        assertThat(api.get("/api/match/current").status()).isEqualTo(401);
        assertThat(api.get("/api/match/preferences").status()).isEqualTo(401);
        assertThat(api.get("/api/topics").status()).isEqualTo(401);
        assertThat(api.post("/api/match/sessions/" + UUID.randomUUID() + "/end", null).status()).isEqualTo(401);
    }

    // ------------------------------------------------------------------ ghép tức thì

    @Test
    @DisplayName("Hai người cùng bậc: người vào sau được MATCHED ngay kèm token đúng uid, người chờ nhận MATCH_FOUND với token của chính mình, cùng một phòng")
    void twoUsersMatch() throws Exception {
        var a = account("B1");
        var b = account("B2");
        var sa = socket(a);
        online(b);
        long ua = userId(a.email());
        long ub = userId(b.email());

        assertThat(status(join(a))).isEqualTo("WAITING");
        var rb = join(b);

        assertThat(rb.status()).isEqualTo(200);
        assertThat(status(rb)).isEqualTo("MATCHED");
        assertThat(rb.<String>at("$.session.status")).isEqualTo("ACTIVE");
        assertThat(((Number) rb.at("$.session.peer.id")).longValue()).isEqualTo(ua);
        String channel = rb.at("$.session.agora.channel");
        assertThat(channel).startsWith("pu");
        assertThat(((Number) rb.at("$.session.agora.uid")).intValue()).isEqualTo((int) ub);
        assertValidAgoraToken(rb.at("$.session.agora.token"), channel, (int) ub);

        String found = sa.await("MATCH_FOUND");
        assertThat(found).as("người chờ nhận MATCH_FOUND").isNotNull();
        assertThat(JsonPath.<String>read(found, "$.session.sessionId")).isEqualTo(sessionOf(rb));
        assertThat(JsonPath.<Integer>read(found, "$.session.peer.id").longValue()).isEqualTo(ub);
        assertThat(JsonPath.<String>read(found, "$.session.agora.channel")).isEqualTo(channel);
        assertThat(JsonPath.<Integer>read(found, "$.session.agora.uid")).isEqualTo((int) ua);
        assertValidAgoraToken(JsonPath.read(found, "$.session.agora.token"), channel, (int) ua);

        assertThat(queueRows()).isZero();
        assertThat(sessionRows()).isEqualTo(1);
        var room = jdbc.queryForMap("select kind, sdk_channel, direct_call_id from call_session");
        assertThat(room.get("kind")).isEqualTo("RANDOM");
        assertThat(room.get("sdk_channel")).isEqualTo(channel);
        assertThat(room.get("direct_call_id")).isNull();

        // hỏi lại: cả hai đều MATCHED, mỗi người có token riêng
        var ca = current(a);
        assertThat(status(ca)).isEqualTo("MATCHED");
        assertValidAgoraToken(ca.at("$.session.agora.token"), channel, (int) ua);
        assertThat(status(current(b))).isEqualTo("MATCHED");

        // cuộc trò chuyện của hai người có NGAY khi ghép xong, cả ba nơi báo cùng một mã
        long conv = ((Number) rb.at("$.session.conversationId")).longValue();
        assertThat(JsonPath.<Integer>read(found, "$.session.conversationId").longValue()).isEqualTo(conv);
        assertThat(((Number) ca.at("$.session.conversationId")).longValue()).isEqualTo(conv);
        assertThat(jdbc.queryForObject("select count(*) from conversation", Integer.class)).isEqualTo(1);
        var convRow = jdbc.queryForMap("select user_a_id, user_b_id, from_match, friend_status from conversation where id = ?", conv);
        assertThat(List.of(((Number) convRow.get("user_a_id")).longValue(), ((Number) convRow.get("user_b_id")).longValue()))
                .containsExactlyInAnyOrder(ua, ub);
        assertThat(convRow.get("from_match")).isEqualTo(true);
        assertThat(convRow.get("friend_status")).isEqualTo("NONE");
    }

    @Test
    @DisplayName("Đã trong một buổi thì bấm tìm lại trả MATCHED của chính buổi đó, không tạo buổi thứ hai")
    void joinWhileMatchedReturnsSameSession() throws Exception {
        var a = account("B1");
        var b = account("B1");
        online(a, b);
        String s = pairUp(a, b);

        var again = join(a);
        assertThat(again.status()).isEqualTo(200);
        assertThat(status(again)).isEqualTo("MATCHED");
        assertThat(sessionOf(again)).isEqualTo(s);
        assertThat(sessionRows()).isEqualTo(1);
        assertThat(queueRows()).isZero();
    }

    // ------------------------------------------------------------------ trình độ

    @Test
    @DisplayName("Mặc định chỉ ghép cùng bậc: B1 và B2 ghép được (cùng bậc B), A1 và C1 thì không")
    void defaultsMatchSameBandOnly() throws Exception {
        var a = account("A1");
        var c = account("C1");
        var b1 = account("B1");
        var b2 = account("B2");
        online(a, c, b1, b2);

        assertThat(status(join(a))).isEqualTo("WAITING");
        assertThat(status(join(c))).isEqualTo("WAITING");
        assertThat(sessionRows()).isZero();

        assertThat(status(join(b1))).isEqualTo("WAITING");
        assertThat(status(join(b2))).isEqualTo("MATCHED");
        assertThat(sessionRows()).isEqualTo(1);
        assertThat(status(current(a))).isEqualTo("WAITING");
        assertThat(status(current(c))).isEqualTo("WAITING");
    }

    @Test
    @DisplayName("Trình độ hai chiều: bên chấp nhận người cao hơn không ghép được với bên chỉ chấp nhận cùng bậc; khi bên kia chấp nhận người thấp hơn thì ghép được")
    void levelFilterIsTwoWay() throws Exception {
        var low = account("B1");
        var high = account("C1");
        online(low, high);
        assertThat(prefs(low, "matchHigher", true).status()).isEqualTo(200);

        assertThat(status(join(low))).isEqualTo("WAITING");
        assertThat(status(join(high))).as("high chỉ chấp nhận cùng bậc").isEqualTo("WAITING");
        // low chờ trước và CHẤP NHẬN high: nếu server chỉ nhìn một chiều thì lượt quét kế tiếp (mỗi giây) sẽ ghép cặp này
        Thread.sleep(2500);
        assertThat(sessionRows()).isZero();

        assertThat(status(leave(high))).isEqualTo("IDLE");
        assertThat(prefs(high, "matchSame", false, "matchLower", true).status()).isEqualTo(200);
        assertThat(status(join(high))).isEqualTo("MATCHED");
        assertThat(sessionRows()).isEqualTo(1);
    }

    @Test
    @DisplayName("Chấp nhận người thấp hơn không cho ghép với người cao hơn mình ngoài ý muốn: C1 (chỉ thấp hơn) không ghép với C2 (cùng bậc đang tắt)")
    void levelFilterRespectsEachSide() throws Exception {
        var a = account("C1");
        var b = account("C2");
        online(a, b);
        assertThat(prefs(a, "matchSame", false, "matchLower", true).status()).isEqualTo(200);

        assertThat(status(join(a))).isEqualTo("WAITING");
        assertThat(status(join(b))).isEqualTo("WAITING");
        assertThat(sessionRows()).isZero();
    }

    // ------------------------------------------------------------------ chủ đề

    @Test
    @DisplayName("Chủ đề: một bên không chọn thì ghép ngay, hai bên có chủ đề chung thì ghép ngay và buổi ghi chủ đề đó")
    void topicsCompatibleMatchImmediately() throws Exception {
        var any = account("B1");
        var x = account("B1");
        var y = account("B1");
        var z = account("B1");
        online(any, x, y, z);
        assertThat(prefs(x, "topics", List.of("TRAVEL", "FOOD")).status()).isEqualTo(200);
        assertThat(prefs(y, "topics", List.of("FOOD")).status()).isEqualTo(200);

        String s1 = pairUp(any, x);
        assertThat(jdbc.queryForObject("select topic from match_session where id = ?", String.class, UUID.fromString(s1))).isNull();

        String s2 = pairUp(y, z);
        // z không chọn chủ đề => ghép ngay, không có chủ đề chung
        assertThat(jdbc.queryForObject("select topic from match_session where id = ?", String.class, UUID.fromString(s2))).isNull();

        var p = account("B1");
        var q = account("B1");
        online(p, q);
        assertThat(prefs(p, "topics", List.of("MUSIC", "FOOD")).status()).isEqualTo(200);
        assertThat(prefs(q, "topics", List.of("FOOD")).status()).isEqualTo(200);
        String s3 = pairUp(p, q);
        assertThat(jdbc.queryForObject("select topic from match_session where id = ?", String.class, UUID.fromString(s3))).isEqualTo("FOOD");
    }

    @Test
    @DisplayName("Hai bên chọn chủ đề khác nhau: chưa ghép ngay, chờ quá thời gian nới thì tự ghép (buổi không có chủ đề chung)")
    void topicsRelaxAfterWaiting() throws Exception {
        var a = account("B1");
        var b = account("B1");
        online(a, b);
        assertThat(prefs(a, "topics", List.of("TRAVEL")).status()).isEqualTo(200);
        assertThat(prefs(b, "topics", List.of("FOOD")).status()).isEqualTo(200);

        assertThat(status(join(a))).isEqualTo("WAITING");
        assertThat(status(join(b))).isEqualTo("WAITING");
        assertThat(sessionRows()).as("chưa tới lúc nới chủ đề").isZero();

        await().atMost(Duration.ofSeconds(12)).until(() -> sessionRows() == 1);
        assertThat(status(current(a))).isEqualTo("MATCHED");
        assertThat(status(current(b))).isEqualTo("MATCHED");
        assertThat(jdbc.queryForObject("select topic from match_session", String.class)).isNull();
    }

    @Test
    @DisplayName("Ưu tiên chủ đề trùng: người mới ghép với người trùng chủ đề dù có người khác (hợp trình độ, không chọn chủ đề) chờ lâu hơn")
    void prefersCommonTopic() throws Exception {
        // anyTopic (B1, chỉ cùng bậc) và travel (A1, cùng bậc hoặc cao hơn) KHÔNG hợp nhau vì anyTopic không nhận người thấp hơn.
        // newcomer (B1, cùng bậc hoặc thấp hơn) hợp với CẢ HAI và không cần nới chủ đề (anyTopic không chọn chủ đề nên ai cũng hợp về chủ đề).
        var anyTopic = account("B1");
        var travel = account("A1");
        var newcomer = account("B1");
        online(anyTopic, travel, newcomer);
        assertThat(prefs(travel, "matchSame", true, "matchHigher", true, "topics", List.of("TRAVEL")).status()).isEqualTo(200);
        assertThat(prefs(newcomer, "matchLower", true, "topics", List.of("TRAVEL")).status()).isEqualTo(200);

        assertThat(status(join(anyTopic))).isEqualTo("WAITING");
        assertThat(status(join(travel))).isEqualTo("WAITING");
        assertThat(sessionRows()).isZero();
        var r = join(newcomer);

        assertThat(status(r)).isEqualTo("MATCHED");
        assertThat(((Number) r.at("$.session.peer.id")).longValue()).as("phải chọn người trùng chủ đề, không phải người chờ lâu nhất")
                .isEqualTo(userId(travel.email()));
        assertThat(r.<String>at("$.session.topic")).isEqualTo("TRAVEL");
        assertThat(status(current(anyTopic))).isEqualTo("WAITING");
    }

    // ------------------------------------------------------------------ chặn và ghép lại

    @Test
    @DisplayName("Đã chặn nhau (theo chiều nào cũng vậy) thì không ghép với nhau")
    void blockedUsersNeverMatch() throws Exception {
        var a = account("B1");
        var b = account("B1");
        online(a, b);
        long conv = openConv(a, b);
        assertThat(api.post("/api/conversations/" + conv + "/block", null, b.accessToken()).status()).isIn(200, 204);

        assertThat(status(join(a))).isEqualTo("WAITING");
        assertThat(status(join(b))).isEqualTo("WAITING");
        Thread.sleep(2500); // hơn hai lượt quét
        assertThat(sessionRows()).isZero();
        assertThat(queueRows()).isEqualTo(2);
    }

    @Test
    @DisplayName("Đã từng luyện với nhau thì không ghép lại (khi tắt allow-rematch); bật lại thì ghép được")
    void noRematchUnlessAllowed() throws Exception {
        var a = account("B1");
        var b = account("B1");
        online(a, b);
        String first = pairUp(a, b);
        assertThat(end(a, first).status()).isEqualTo(200);

        ReflectionTestUtils.setField(maker, "allowRematch", false);
        try {
            assertThat(status(join(a))).isEqualTo("WAITING");
            assertThat(status(join(b))).isEqualTo("WAITING");
            Thread.sleep(2500);
            assertThat(sessionRows()).as("chỉ còn buổi cũ").isEqualTo(1);
        } finally {
            ReflectionTestUtils.setField(maker, "allowRematch", true);
        }
        await().atMost(Duration.ofSeconds(8)).until(() -> sessionRows() == 2);
    }

    // ------------------------------------------------------------------ bận

    @Test
    @DisplayName("Đang chờ ghép hay đang trong buổi thì bạn bè gọi video bị ghi BUSY (không đổ chuông)")
    void friendCallSeesBusy() throws Exception {
        var a = account("B1");
        var b = account("B1");
        var f = account("B1");
        online(a, b, f);
        long conv = friends(a, f);

        assertThat(status(join(a))).isEqualTo("WAITING");
        var waiting = api.post("/api/conversations/" + conv + "/call", null, f.accessToken());
        assertThat(waiting.status()).isEqualTo(201);
        assertThat(waiting.<String>at("$.status")).isEqualTo("BUSY");

        assertThat(status(join(b))).isEqualTo("MATCHED");
        var inSession = api.post("/api/conversations/" + conv + "/call", null, f.accessToken());
        assertThat(inSession.<String>at("$.status")).isEqualTo("BUSY");
    }

    @Test
    @DisplayName("Đang bận cuộc gọi bạn bè (gọi đi hoặc được gọi) thì không tìm được bạn luyện: 409 ALREADY_IN_CALL, không có dòng hàng đợi")
    void cannotJoinWhileInDirectCall() throws Exception {
        var a = account("B1");
        var f = account("B1");
        online(a, f);
        long conv = friends(a, f);
        var call = api.post("/api/conversations/" + conv + "/call", null, f.accessToken());
        assertThat(call.<String>at("$.status")).isEqualTo("RINGING");

        var caller = join(f);
        assertThat(caller.status()).isEqualTo(409);
        assertThat(caller.code()).isEqualTo("ALREADY_IN_CALL");
        var callee = join(a);
        assertThat(callee.status()).isEqualTo(409);
        assertThat(callee.code()).isEqualTo("ALREADY_IN_CALL");
        assertThat(queueRows()).isZero();
    }

    @Test
    @DisplayName("Đang chờ ghép hoặc trong buổi thì bấm gọi bạn bè bị từ chối 409 ALREADY_IN_CALL")
    void cannotStartFriendCallWhileMatching() throws Exception {
        var a = account("B1");
        var b = account("B1");
        var f = account("B1");
        online(a, b, f);
        long conv = friends(a, f);

        assertThat(status(join(a))).isEqualTo("WAITING");
        var waiting = api.post("/api/conversations/" + conv + "/call", null, a.accessToken());
        assertThat(waiting.status()).isEqualTo(409);
        assertThat(waiting.code()).isEqualTo("ALREADY_IN_CALL");

        assertThat(status(join(b))).isEqualTo("MATCHED");
        var inSession = api.post("/api/conversations/" + conv + "/call", null, a.accessToken());
        assertThat(inSession.code()).isEqualTo("ALREADY_IN_CALL");
        assertThat(jdbc.queryForObject("select count(*) from direct_call", Integer.class)).isZero();
    }

    // ------------------------------------------------------------------ kết thúc

    @Test
    @DisplayName("Kết thúc buổi: người bấm nhận kết quả, người kia nhận SESSION_ENDED byPeer, mở cuộc trò chuyện của hai người, cả hai rảnh lại")
    void endSession() throws Exception {
        var a = account("B1");
        var b = account("B1");
        var sa = socket(a);
        var sb = socket(b);
        String s = pairUp(a, b);
        assertThat(sa.await("MATCH_FOUND")).isNotNull();

        var r = end(a, s);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.reason")).isEqualTo("END");
        assertThat(r.<String>at("$.sessionId")).isEqualTo(s);
        long conv = ((Number) r.at("$.conversationId")).longValue();
        assertThat(jdbc.queryForObject("select count(*) from conversation where id = ?", Integer.class, conv)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from conversation", Integer.class)).as("vẫn chỉ một cuộc trò chuyện từ lúc ghép").isEqualTo(1);
        assertThat(dbStatus(s)).isEqualTo("ENDED");
        assertThat(dbReason(s)).isEqualTo("END");
        assertThat(jdbc.queryForObject("select ended_at is not null from call_session where match_session_id = ?", Boolean.class,
                UUID.fromString(s))).isTrue();

        String eb = sb.await("SESSION_ENDED");
        assertThat(eb).isNotNull();
        assertThat(JsonPath.<String>read(eb, "$.reason")).isEqualTo("END");
        assertThat(JsonPath.<Boolean>read(eb, "$.byPeer")).isTrue();
        assertThat(JsonPath.<Integer>read(eb, "$.conversationId").longValue()).isEqualTo(conv);
        String ea = sa.await("SESSION_ENDED");
        assertThat(JsonPath.<Boolean>read(ea, "$.byPeer")).isFalse();

        assertThat(status(current(a))).isEqualTo("IDLE");
        assertThat(status(current(b))).isEqualTo("IDLE");
        // người kia bấm sau: vẫn nhận kết quả cuối, không đổi gì
        var late = end(b, s);
        assertThat(late.status()).isEqualTo(200);
        assertThat(late.<String>at("$.reason")).isEqualTo("END");
        assertThat(((Number) late.at("$.conversationId")).longValue()).isEqualTo(conv);
        assertThat(end(a, s).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Người ngoài buổi hoặc mã không có thì 404 SESSION_NOT_FOUND, và buổi không bị ảnh hưởng")
    void strangerCannotEnd() throws Exception {
        var a = account("B1");
        var b = account("B1");
        var x = account("B1");
        online(a, b, x);
        String s = pairUp(a, b);

        var r = end(x, s);
        assertThat(r.status()).isEqualTo(404);
        assertThat(r.code()).isEqualTo("SESSION_NOT_FOUND");
        assertThat(next(x, s).status()).isEqualTo(404);
        assertThat(end(a, UUID.randomUUID().toString()).status()).isEqualTo(404);
        assertThat(dbStatus(s)).isEqualTo("ACTIVE");
        assertThat(queueRows()).isZero();
    }

    @Test
    @DisplayName("Phút luyện: buổi từ 30 giây tính cho CẢ HAI (HUMAN, ref match:id), buổi ngắn hơn không tính")
    void practiceMinutes() throws Exception {
        var a = account("B1");
        var b = account("B1");
        var c = account("B1");
        var d = account("B1");
        online(a, b, c, d);

        String longSession = pairUp(a, b);
        jdbc.update("update match_session set started_at = now() - interval '120 seconds' where id = ?", UUID.fromString(longSession));
        var r = end(a, longSession);
        assertThat(r.<Integer>at("$.durationSeconds")).isBetween(119, 125);
        var rows = jdbc.queryForList("select user_id, kind, peer_id, duration_seconds, source_ref from practice_log order by user_id");
        assertThat(rows).hasSize(2);
        assertThat(rows).allSatisfy(row -> {
            assertThat(row.get("kind")).isEqualTo("HUMAN");
            assertThat(row.get("source_ref")).isEqualTo("match:" + longSession);
            assertThat(((Number) row.get("duration_seconds")).intValue()).isBetween(119, 125);
        });
        assertThat(rows.stream().map(m -> ((Number) m.get("user_id")).longValue()).toList())
                .containsExactlyInAnyOrder(userId(a.email()), userId(b.email()));

        String shortSession = pairUp(c, d);
        assertThat(end(c, shortSession).<Integer>at("$.durationSeconds")).isLessThan(30);
        assertThat(jdbc.queryForObject("select count(*) from practice_log", Integer.class)).as("buổi ngắn không thêm dòng nào").isEqualTo(2);
    }

    @Test
    @DisplayName("Hai người cùng bấm kết thúc một lúc: chỉ một bên thắng, phút luyện ghi đúng một lần cho mỗi người, chỉ một sự kiện SESSION_ENDED mỗi bên")
    void simultaneousEnd() throws Exception {
        var a = account("B1");
        var b = account("B1");
        var sa = socket(a);
        var sb = socket(b);
        String s = pairUp(a, b);
        jdbc.update("update match_session set started_at = now() - interval '90 seconds' where id = ?", UUID.fromString(s));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch go = new CountDownLatch(1);
            Future<Api.Resp> fa = pool.submit(() -> {
                go.await();
                return end(a, s);
            });
            Future<Api.Resp> fb = pool.submit(() -> {
                go.await();
                return end(b, s);
            });
            go.countDown();
            assertThat(fa.get().status()).isEqualTo(200);
            assertThat(fb.get().status()).isEqualTo(200);
        } finally {
            pool.shutdownNow();
        }

        assertThat(dbStatus(s)).isEqualTo("ENDED");
        assertThat(jdbc.queryForObject("select count(*) from practice_log", Integer.class)).isEqualTo(2);
        assertThat(sa.await("SESSION_ENDED")).isNotNull();
        assertThat(sb.await("SESSION_ENDED")).isNotNull();
        assertThat(sa.none("SESSION_ENDED")).as("không có sự kiện thứ hai").isTrue();
        assertThat(sb.none("SESSION_ENDED")).isTrue();
    }

    @Test
    @DisplayName("Chặn nhau khi đang trong buổi (đã có cuộc trò chuyện từ trước): buổi kết thúc ngay")
    void blockEndsSession() throws Exception {
        var a = account("B1");
        var b = account("B1");
        var sb = socket(b);
        online(a);
        long conv = openConv(a, b);
        String s = pairUp(a, b);

        assertThat(api.post("/api/conversations/" + conv + "/block", null, a.accessToken()).status()).isIn(200, 204);

        assertThat(dbStatus(s)).isEqualTo("ENDED");
        assertThat(sb.await("SESSION_ENDED")).isNotNull();
        assertThat(status(current(b))).isEqualTo("IDLE");
    }

    // ------------------------------------------------------------------ chat trong lúc gọi

    private List<Long> conversationIds(Account who) {
        var r = api.get("/api/conversations", who.accessToken());
        assertThat(r.status()).isEqualTo(200);
        return r.<List<Number>>at("$[*].id").stream().map(Number::longValue).toList();
    }

    @Test
    @DisplayName("Chat trong lúc gọi là chat riêng: hai người nhắn qua /app/dm/send bằng conversationId của buổi, tin nhận ở /user/queue/dm, lịch sử lấy bằng API chat thường")
    void chatDuringSessionUsesDirectChat() throws Exception {
        var a = account("B1");
        var b = account("B1");
        DmSocket da = dmSocket(a);
        DmSocket db = dmSocket(b);
        String s = pairUp(a, b);
        long conv = ((Number) current(a).at("$.session.conversationId")).longValue();

        da.send(conv, UUID.randomUUID().toString(), "Hello from the call");
        assertThat(da.awaitEvent("ACK", WAIT)).isNotNull();
        String got = db.awaitEvent("MESSAGE", WAIT);
        assertThat(got).isNotNull();
        assertThat(JsonPath.<String>read(got, "$.message.content")).isEqualTo("Hello from the call");
        assertThat(JsonPath.<Integer>read(got, "$.message.senderId").longValue()).isEqualTo(userId(a.email()));

        db.send(conv, UUID.randomUUID().toString(), "Hi, nice to meet you");
        assertThat(db.awaitEvent("ACK", WAIT)).isNotNull();
        assertThat(da.awaitEvent("MESSAGE", WAIT)).isNotNull();

        var history = api.get("/api/conversations/" + conv + "/messages", a.accessToken());
        assertThat(history.status()).isEqualTo(200);
        assertThat(history.<List<Object>>at("$.messages")).hasSize(2);
        assertThat(dbStatus(s)).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("Danh sách tin nhắn: cuộc trò chuyện do ghép cặp tạo hiện trong lúc đang gọi, bấm Next mà chưa nhắn gì thì ẨN, có tin đầu tiên thì hiện lại")
    void matchConversationVisibility() throws Exception {
        var a = account("B1");
        var b = account("B1");
        online(a, b);
        String s = pairUp(a, b);
        long conv = ((Number) current(a).at("$.session.conversationId")).longValue();

        assertThat(conversationIds(a)).as("đang trong buổi").containsExactly(conv);
        assertThat(conversationIds(b)).containsExactly(conv);

        assertThat(end(a, s).status()).isEqualTo(200);
        assertThat(conversationIds(a)).as("buổi đã kết thúc, chưa có tin, chưa là bạn").isEmpty();
        assertThat(conversationIds(b)).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from conversation", Integer.class)).as("vẫn tồn tại ở phía sau").isEqualTo(1);

        // vẫn mở được và nhắn được; có tin đầu tiên thì hiện ra ở cả hai bên
        DmSocket da = dmSocket(a);
        da.send(conv, UUID.randomUUID().toString(), "Nice talking to you");
        assertThat(da.awaitEvent("ACK", WAIT)).isNotNull();
        assertThat(conversationIds(a)).containsExactly(conv);
        assertThat(conversationIds(b)).containsExactly(conv);
    }

    @Test
    @DisplayName("Sau khi buổi kết thúc, hai người chưa là bạn VẪN nhắn được cho nhau")
    void strangersCanChatAfterSession() throws Exception {
        var a = account("B1");
        var b = account("B1");
        online(a, b);
        String s = pairUp(a, b);
        long conv = ((Number) current(a).at("$.session.conversationId")).longValue();
        assertThat(end(b, s).status()).isEqualTo(200);

        DmSocket da = dmSocket(a);
        DmSocket db = dmSocket(b);
        da.send(conv, UUID.randomUUID().toString(), "Can we keep chatting?");
        assertThat(da.awaitEvent("ACK", WAIT)).isNotNull();
        assertThat(db.awaitEvent("MESSAGE", WAIT)).isNotNull();
        assertThat(da.awaitError(QUIET)).isNull();
    }

    @Test
    @DisplayName("Hai người thành bạn thì cuộc trò chuyện hiện trong danh sách dù chưa có tin; cuộc trò chuyện tạo theo cách khác (không qua ghép cặp) luôn hiện như cũ")
    void friendsAndNonMatchConversationsAreVisible() throws Exception {
        var a = account("B1");
        var b = account("B1");
        var c = account("B1");
        var d = account("B1");
        online(a, b);
        String s = pairUp(a, b);
        long conv = ((Number) current(a).at("$.session.conversationId")).longValue();
        assertThat(end(a, s).status()).isEqualTo(200);
        assertThat(conversationIds(a)).isEmpty();

        assertThat(api.post("/api/conversations/" + conv + "/friend-request", null, a.accessToken()).status()).isEqualTo(200);
        assertThat(conversationIds(a)).as("đã gửi lời mời kết bạn").containsExactly(conv);
        assertThat(api.post("/api/conversations/" + conv + "/friend-request/accept", null, b.accessToken()).status()).isEqualTo(200);
        assertThat(conversationIds(b)).as("đã là bạn").containsExactly(conv);

        long other = openConv(c, d);                     // đường tạo cuộc trò chuyện cũ (không qua ghép cặp), chưa có tin
        assertThat(conversationIds(c)).containsExactly(other);
        assertThat(jdbc.queryForObject("select from_match from conversation where id = ?", Boolean.class, other)).isFalse();
    }

    @Test
    @DisplayName("Ghép lại người đã có cuộc trò chuyện từ trước (bật allow-rematch): giữ nguyên cuộc trò chuyện cũ, không đổi cờ ẩn")
    void rematchKeepsExistingConversation() throws Exception {
        var a = account("B1");
        var b = account("B1");
        online(a, b);
        long old = openConv(a, b);                       // cuộc trò chuyện cũ (from_match = false)

        pairUp(a, b);

        assertThat(((Number) current(a).at("$.session.conversationId")).longValue()).isEqualTo(old);
        assertThat(jdbc.queryForObject("select count(*) from conversation", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select from_match from conversation", Boolean.class)).isFalse();
    }

    // ------------------------------------------------------------------ mic / camera

    private Api.Resp media(Account who, String sessionId, String json) {
        return api.put("/api/match/sessions/" + sessionId + "/status", json, who.accessToken());
    }

    @Test
    @DisplayName("Báo mic/camera: 204, người kia nhận PEER_MEDIA kèm trạng thái đầy đủ (báo từng phần được), người báo không nhận lại, mở lại app đọc được ở /current")
    void mediaStatusReachesPeer() throws Exception {
        var a = account("B1");
        var b = account("B1");
        var sa = socket(a);
        var sb = socket(b);
        String s = pairUp(a, b);
        assertThat(status(current(a))).isEqualTo("MATCHED");
        assertThat(current(b).<Object>at("$.session.peerMic")).as("chưa ai báo").isNull();

        assertThat(media(a, s, Json.of("mic", false)).status()).isEqualTo(204);
        String first = sb.await("PEER_MEDIA");
        assertThat(first).isNotNull();
        assertThat(JsonPath.<String>read(first, "$.sessionId")).isEqualTo(s);
        assertThat(JsonPath.<Boolean>read(first, "$.mic")).isFalse();
        assertThat(JsonPath.<Object>read(first, "$.camera")).as("camera chưa báo").isNull();

        assertThat(media(a, s, Json.of("camera", true)).status()).isEqualTo(204);
        String second = sb.await("PEER_MEDIA");
        assertThat(JsonPath.<Boolean>read(second, "$.mic")).as("mic giữ nguyên từ lần trước").isFalse();
        assertThat(JsonPath.<Boolean>read(second, "$.camera")).isTrue();
        assertThat(sa.none("PEER_MEDIA")).as("người báo không nhận lại").isTrue();

        var seenByB = current(b);
        assertThat(seenByB.<Boolean>at("$.session.peerMic")).isFalse();
        assertThat(seenByB.<Boolean>at("$.session.peerCamera")).isTrue();
        assertThat(current(a).<Object>at("$.session.peerMic")).as("b chưa báo").isNull();

        // chiều ngược lại: b báo, a nhận, và không đè lên trạng thái của a
        assertThat(media(b, s, Json.of("mic", true, "camera", false)).status()).isEqualTo(204);
        String third = sa.await("PEER_MEDIA");
        assertThat(JsonPath.<Boolean>read(third, "$.mic")).isTrue();
        assertThat(JsonPath.<Boolean>read(third, "$.camera")).isFalse();
        assertThat(current(b).<Boolean>at("$.session.peerMic")).isFalse();
    }

    @Test
    @DisplayName("Báo mic/camera sai: thiếu cả hai 400, người ngoài buổi 404, buổi đã kết thúc 409 SESSION_ENDED, chưa đăng nhập 401; không ai nhận sự kiện")
    void mediaStatusValidation() throws Exception {
        var a = account("B1");
        var b = account("B1");
        var x = account("B1");
        var sb = socket(b);
        online(a, x);
        String s = pairUp(a, b);

        var empty = media(a, s, "{}");
        assertThat(empty.status()).isEqualTo(400);
        assertThat(empty.code()).isEqualTo("VALIDATION_ERROR");
        var stranger = media(x, s, Json.of("mic", false));
        assertThat(stranger.status()).isEqualTo(404);
        assertThat(stranger.code()).isEqualTo("SESSION_NOT_FOUND");
        assertThat(media(a, UUID.randomUUID().toString(), Json.of("mic", false)).status()).isEqualTo(404);
        assertThat(api.put("/api/match/sessions/" + s + "/status", Json.of("mic", false), null).status()).isEqualTo(401);
        assertThat(sb.none("PEER_MEDIA")).isTrue();

        assertThat(end(a, s).status()).isEqualTo(200);
        var ended = media(a, s, Json.of("mic", false));
        assertThat(ended.status()).isEqualTo(409);
        assertThat(ended.code()).isEqualTo("SESSION_ENDED");
    }

    // ------------------------------------------------------------------ đánh giá 👍/👎

    private Api.Resp rate(Account who, String sessionId, Object rating) {
        return api.post("/api/match/sessions/" + sessionId + "/rating", Json.of("rating", rating), who.accessToken());
    }

    private Integer dbRating(String sessionId, String column) {
        return jdbc.queryForObject("select " + column + " from match_session where id = ?", Integer.class, UUID.fromString(sessionId));
    }

    @Test
    @DisplayName("Đánh giá: chỉ sau khi buổi kết thúc (409 SESSION_NOT_ENDED), ghi đúng cột của người đánh giá, đánh giá lại ghi đè, không đụng đánh giá của người kia")
    void ratingAfterSession() throws Exception {
        var a = account("B1");
        var b = account("B1");
        online(a, b);
        String s = pairUp(a, b);
        long ua = userId(a.email());
        long ub = userId(b.email());
        String colA = ua < ub ? "rating_a" : "rating_b";
        String colB = ua < ub ? "rating_b" : "rating_a";

        var early = rate(a, s, 1);
        assertThat(early.status()).isEqualTo(409);
        assertThat(early.code()).isEqualTo("SESSION_NOT_ENDED");
        assertThat(dbRating(s, "rating_a")).isNull();

        assertThat(end(a, s).status()).isEqualTo(200);
        assertThat(rate(a, s, 1).status()).isEqualTo(204);
        assertThat(dbRating(s, colA)).isEqualTo(1);
        assertThat(dbRating(s, colB)).as("người kia chưa đánh giá").isNull();

        assertThat(rate(b, s, -1).status()).isEqualTo(204);
        assertThat(dbRating(s, colB)).isEqualTo(-1);
        assertThat(dbRating(s, colA)).as("đánh giá của a không bị đè").isEqualTo(1);

        assertThat(rate(a, s, -1).status()).as("đánh giá lại").isEqualTo(204);
        assertThat(dbRating(s, colA)).isEqualTo(-1);
        assertThat(dbRating(s, colB)).isEqualTo(-1);
    }

    @Test
    @DisplayName("Đánh giá sai: rating khác 1 và -1 là 400 (0, 2, thiếu), người ngoài buổi 404, chưa đăng nhập 401; không ghi gì")
    void ratingValidation() throws Exception {
        var a = account("B1");
        var b = account("B1");
        var x = account("B1");
        online(a, b);
        String s = pairUp(a, b);
        assertThat(end(a, s).status()).isEqualTo(200);

        for (Object bad : new Object[] {0, 2, -2, 100}) {
            var r = rate(a, s, bad);
            assertThat(r.status()).as("rating %s", bad).isEqualTo(400);
            assertThat(r.code()).isEqualTo("VALIDATION_ERROR");
        }
        assertThat(api.post("/api/match/sessions/" + s + "/rating", "{}", a.accessToken()).status()).isEqualTo(400);
        var stranger = rate(x, s, 1);
        assertThat(stranger.status()).isEqualTo(404);
        assertThat(stranger.code()).isEqualTo("SESSION_NOT_FOUND");
        assertThat(rate(a, UUID.randomUUID().toString(), 1).status()).isEqualTo(404);
        assertThat(api.post("/api/match/sessions/" + s + "/rating", Json.of("rating", 1)).status()).isEqualTo(401);
        assertThat(dbRating(s, "rating_a")).isNull();
        assertThat(dbRating(s, "rating_b")).isNull();
    }

    // ------------------------------------------------------------------ Next

    @Test
    @DisplayName("Next khi chưa có ai chờ: buổi cũ kết thúc lý do NEXT, người kia nhận SESSION_ENDED byPeer và rảnh, người bấm quay lại WAITING")
    void nextWithNobodyWaiting() throws Exception {
        var a = account("B1");
        var b = account("B1");
        var sb = socket(b);
        online(a);
        String s = pairUp(a, b);

        var r = next(a, s);

        assertThat(r.status()).isEqualTo(200);
        assertThat(status(r)).isEqualTo("WAITING");
        assertThat(dbReason(s)).isEqualTo("NEXT");
        String e = sb.await("SESSION_ENDED");
        assertThat(JsonPath.<String>read(e, "$.reason")).isEqualTo("NEXT");
        assertThat(JsonPath.<Boolean>read(e, "$.byPeer")).isTrue();
        assertThat(status(current(b))).isEqualTo("IDLE");
        assertThat(queueRows()).isEqualTo(1);
    }

    @Test
    @DisplayName("Next khi đã có người chờ: buổi cũ kết thúc và người bấm được ghép ngay với người đang chờ")
    void nextMatchesWaitingUser() throws Exception {
        var a = account("B1");
        var b = account("B1");
        var c = account("B1");
        online(a, b, c);
        String s = pairUp(a, b);
        assertThat(status(join(c))).isEqualTo("WAITING");

        var r = next(a, s);

        assertThat(status(r)).isEqualTo("MATCHED");
        assertThat(((Number) r.at("$.session.peer.id")).longValue()).isEqualTo(userId(c.email()));
        assertThat(sessionOf(r)).isNotEqualTo(s);
        assertThat(dbStatus(s)).isEqualTo("ENDED");
        assertThat(queueRows()).isZero();
    }

    // ------------------------------------------------------------------ mất kết nối

    @Test
    @DisplayName("Người kia rớt mạng rồi quay lại trong thời gian ân hạn: nhận PEER_DISCONNECTED rồi PEER_RECONNECTED, buổi vẫn ACTIVE")
    void peerReconnects() throws Exception {
        var a = account("B1");
        var b = account("B1");
        var sa = socket(a);
        var sb = socket(b);
        String s = pairUp(a, b);

        sb.ws.close();
        assertThat(sa.await("PEER_DISCONNECTED", Duration.ofSeconds(5))).as("a được báo b rớt mạng").isNotNull();

        online(b);
        String back = sa.await("PEER_RECONNECTED", Duration.ofSeconds(5));
        assertThat(back).isNotNull();
        assertThat(JsonPath.<String>read(back, "$.sessionId")).isEqualTo(s);
        Thread.sleep(3500); // quá thời gian ân hạn: nếu theo dõi sai thì buổi đã bị kết thúc
        assertThat(dbStatus(s)).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("Người kia rớt mạng quá thời gian ân hạn: buổi kết thúc lý do DISCONNECT, a nhận SESSION_ENDED (byPeer false) và rảnh lại")
    void peerDisconnectsForGood() throws Exception {
        var a = account("B1");
        var b = account("B1");
        var sa = socket(a);
        var sb = socket(b);
        String s = pairUp(a, b);

        sb.ws.close();

        String e = sa.await("SESSION_ENDED", Duration.ofSeconds(15));
        assertThat(e).as("a được báo buổi đã kết thúc").isNotNull();
        assertThat(JsonPath.<String>read(e, "$.reason")).isEqualTo("DISCONNECT");
        assertThat(JsonPath.<Boolean>read(e, "$.byPeer")).isFalse();
        assertThat(dbStatus(s)).isEqualTo("ENDED");
        assertThat(dbReason(s)).isEqualTo("DISCONNECT");
        assertThat(status(current(a))).isEqualTo("IDLE");
        assertThat(jdbc.queryForObject("select count(*) from conversation", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("Người đang chờ mà mất kết nối quá lâu bị rút khỏi hàng đợi, không làm người khác chờ một người đã đi")
    void offlineWaiterIsRemoved() throws Exception {
        var a = account("B1");
        var sa = socket(a);
        assertThat(status(join(a))).isEqualTo("WAITING");
        assertThat(queueRows()).isEqualTo(1);

        sa.ws.close();

        await().atMost(Duration.ofSeconds(20)).until(() -> queueRows() == 0);
        assertThat(status(current(a))).isEqualTo("IDLE");
    }

    @Test
    @DisplayName("Người đang chờ vẫn kết nối thì KHÔNG bị rút khỏi hàng đợi dù chờ lâu hơn thời gian ân hạn")
    void onlineWaiterStays() throws Exception {
        var a = account("B1");
        online(a);
        assertThat(status(join(a))).isEqualTo("WAITING");

        Thread.sleep(8000); // hơn thời gian ân hạn mất kết nối (6 giây)

        assertThat(queueRows()).isEqualTo(1);
        assertThat(status(current(a))).isEqualTo("WAITING");
    }

    // ------------------------------------------------------------------ nhật ký hàng đợi (match_queue_log)

    private List<String> queueLog(Account who) {
        return jdbc.queryForList("select outcome from match_queue_log where user_id = ? order by id", String.class, userId(who.email()));
    }

    @Test
    @DisplayName("Nhật ký hàng đợi: ghép xong thì CẢ HAI người có một dòng MATCHED; người đang chờ chưa có dòng nào")
    void queueLogMatched() throws Exception {
        var a = account("B1");
        var b = account("B1");
        online(a, b);
        assertThat(status(join(a))).isEqualTo("WAITING");
        assertThat(queueLog(a)).as("còn đang chờ thì chưa có kết cục").isEmpty();
        Thread.sleep(300);   // chờ một chút để thời gian chờ có giá trị dương

        assertThat(status(join(b))).isEqualTo("MATCHED");

        assertThat(queueLog(a)).containsExactly("MATCHED");
        assertThat(queueLog(b)).containsExactly("MATCHED");
        // a vào trước nên chờ lâu hơn b; thời gian chờ của a tối thiểu bằng khoảng nghỉ ở trên, và dòng nhật ký nhớ đúng lúc vào hàng đợi
        double waitA = jdbc.queryForObject("select extract(epoch from left_at - enqueued_at) from match_queue_log where user_id = ?", Double.class, userId(a.email()));
        double waitB = jdbc.queryForObject("select extract(epoch from left_at - enqueued_at) from match_queue_log where user_id = ?", Double.class, userId(b.email()));
        assertThat(waitA).isGreaterThanOrEqualTo(0.3).isLessThan(30);
        assertThat(waitB).isGreaterThanOrEqualTo(0).isLessThan(waitA);
    }

    @Test
    @DisplayName("Nhật ký hàng đợi: tự hủy tìm ghi CANCELLED đúng một dòng; hủy lặp lại và hủy khi không chờ không ghi thêm")
    void queueLogCancelled() {
        var a = account("B1");
        var idle = account("B1");
        assertThat(status(join(a))).isEqualTo("WAITING");

        assertThat(status(leave(a))).isEqualTo("IDLE");
        assertThat(status(leave(a))).isEqualTo("IDLE");        // hủy lần hai: vô hại
        assertThat(status(leave(idle))).isEqualTo("IDLE");     // chưa từng tìm mà bấm hủy

        assertThat(queueLog(a)).containsExactly("CANCELLED");
        assertThat(queueLog(idle)).isEmpty();
    }

    @Test
    @DisplayName("Nhật ký hàng đợi: nhiều lệnh hủy cùng lúc chỉ ghi MỘT dòng (xóa dòng hàng đợi và ghi nhật ký là một câu lệnh)")
    void queueLogConcurrentCancel() throws Exception {
        var a = account("B1");
        assertThat(status(join(a))).isEqualTo("WAITING");

        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            CountDownLatch go = new CountDownLatch(1);
            List<Future<Api.Resp>> calls = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                calls.add(pool.submit(() -> {
                    go.await();
                    return leave(a);
                }));
            }
            go.countDown();
            for (var f : calls) {
                assertThat(f.get().status()).isEqualTo(200);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(queueLog(a)).containsExactly("CANCELLED");
    }

    @Test
    @DisplayName("Nhật ký hàng đợi: Next rồi tìm tiếp thì lượt cũ đã là MATCHED, lượt mới đang chờ chưa có dòng")
    void queueLogAfterNext() throws Exception {
        var a = account("B1");
        var b = account("B1");
        online(a, b);
        String s = pairUp(a, b);

        assertThat(status(next(a, s))).isEqualTo("WAITING");

        assertThat(queueLog(a)).as("lượt ghép đầu đã ghi, lượt đang chờ sau Next chưa có kết cục").containsExactly("MATCHED");
        assertThat(queueLog(b)).containsExactly("MATCHED");
    }

    @Test
    @DisplayName("Nhật ký hàng đợi: mất kết nối quá lâu khi đang chờ bị rút và ghi DISCONNECTED")
    void queueLogDisconnected() throws Exception {
        var a = account("B1");
        var sa = socket(a);
        assertThat(status(join(a))).isEqualTo("WAITING");

        sa.ws.close();

        await().atMost(Duration.ofSeconds(20)).until(() -> queueRows() == 0);
        assertThat(queueLog(a)).containsExactly("DISCONNECTED");
    }

    // ------------------------------------------------------------------ chạy đua

    @Test
    @DisplayName("Hai người cùng bấm tìm một lúc khi đã có một người chờ: đúng một người được ghép, người kia vẫn chờ, không ai ở hai buổi")
    void twoJoinersOneWaiter() throws Exception {
        var w = account("B1");
        var y = account("B1");
        var z = account("B1");
        online(w, y, z);
        assertThat(status(join(w))).isEqualTo("WAITING");

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch go = new CountDownLatch(1);
            Future<Api.Resp> fy = pool.submit(() -> {
                go.await();
                return join(y);
            });
            Future<Api.Resp> fz = pool.submit(() -> {
                go.await();
                return join(z);
            });
            go.countDown();
            assertThat(fy.get().status()).isEqualTo(200);
            assertThat(fz.get().status()).isEqualTo(200);
        } finally {
            pool.shutdownNow();
        }

        assertThat(sessionRows()).isEqualTo(1);
        assertThat(queueRows()).isEqualTo(1);
        int matched = 0;
        for (Account u : List.of(w, y, z)) {
            if ("MATCHED".equals(status(current(u)))) {
                matched++;
            }
        }
        assertThat(matched).isEqualTo(2);
    }

    @Test
    @DisplayName("Mười người cùng bấm tìm một lúc: đúng 5 buổi, mỗi người nằm trong đúng một buổi, hàng đợi trống")
    void manyJoinAtOnce() throws Exception {
        List<Account> users = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            users.add(account("B1"));
        }
        for (Account u : users) {
            online(u);
        }

        ExecutorService pool = Executors.newFixedThreadPool(10);
        try {
            CountDownLatch go = new CountDownLatch(1);
            List<Future<Api.Resp>> futures = new ArrayList<>();
            for (Account u : users) {
                futures.add(pool.submit(() -> {
                    go.await();
                    return join(u);
                }));
            }
            go.countDown();
            for (Future<Api.Resp> f : futures) {
                assertThat(f.get().status()).isEqualTo(200);
            }
        } finally {
            pool.shutdownNow();
        }

        await().atMost(Duration.ofSeconds(10)).until(() -> sessionRows() == 5 && queueRows() == 0);
        for (Account u : users) {
            long id = userId(u.email());
            assertThat(jdbc.queryForObject("select count(*) from match_session where status = 'ACTIVE' and (user_a_id = ? or user_b_id = ?)",
                    Integer.class, id, id)).as("số buổi của người dùng %d", id).isEqualTo(1);
            assertThat(status(current(u))).isEqualTo("MATCHED");
        }
        assertThat(jdbc.queryForObject("select count(distinct sdk_channel) from call_session", Integer.class)).isEqualTo(5);
    }

    // ------------------------------------------------------------------ bộ lọc & chủ đề

    @Test
    @DisplayName("Bộ lọc mặc định: cùng bậc, không chủ đề. Sửa từng phần: trường không gửi giữ nguyên")
    void preferencesDefaultsAndPartialUpdate() {
        var a = newVerifiedAccount();
        var got = api.get("/api/match/preferences", a.accessToken());
        assertThat(got.status()).isEqualTo(200);
        assertThat(got.<Boolean>at("$.matchSame")).isTrue();
        assertThat(got.<Boolean>at("$.matchLower")).isFalse();
        assertThat(got.<Boolean>at("$.matchHigher")).isFalse();
        assertThat(got.<List<String>>at("$.topics")).isEmpty();

        var up = prefs(a, "matchHigher", true, "topics", List.of("FOOD", "TRAVEL", "FOOD"));
        assertThat(up.status()).isEqualTo(200);
        assertThat(up.<Boolean>at("$.matchSame")).isTrue();
        assertThat(up.<Boolean>at("$.matchHigher")).isTrue();
        assertThat(up.<List<String>>at("$.topics")).containsExactly("FOOD", "TRAVEL");

        var onlyTopics = prefs(a, "topics", List.of());
        assertThat(onlyTopics.<Boolean>at("$.matchHigher")).as("không gửi thì giữ nguyên").isTrue();
        assertThat(onlyTopics.<List<String>>at("$.topics")).isEmpty();
        assertThat(api.get("/api/match/preferences", a.accessToken()).<Boolean>at("$.matchHigher")).isTrue();
    }

    @Test
    @DisplayName("Bộ lọc sai bị từ chối 400 và không đổi gì: tắt hết cờ trình độ, chủ đề lạ, quá 5 chủ đề")
    void preferencesValidation() {
        var a = newVerifiedAccount();

        var none = prefs(a, "matchSame", false);
        assertThat(none.status()).isEqualTo(400);
        assertThat(none.code()).isEqualTo("VALIDATION_ERROR");
        assertThat(prefs(a, "topics", List.of("NOPE")).status()).isEqualTo(400);
        assertThat(prefs(a, "topics", List.of("TECH", "TRAVEL", "WORK", "MOVIES", "MUSIC", "FOOD")).status()).isEqualTo(400);
        assertThat(prefs(a, "matchSame", false, "topics", List.of("NOPE")).status()).isEqualTo(400);

        var got = api.get("/api/match/preferences", a.accessToken());
        assertThat(got.<Boolean>at("$.matchSame")).isTrue();
        assertThat(got.<List<String>>at("$.topics")).isEmpty();
        assertThat(prefs(a, "matchSame", false, "matchLower", true).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Danh sách chủ đề: 10 chủ đề có sẵn từ migration (admin thêm bớt thì đổi), có mã và tên tiếng Việt, theo thứ tự hiển thị")
    void topicsList() {
        var a = newVerifiedAccount();
        var r = api.get("/api/topics", a.accessToken());
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<List<Object>>at("$")).hasSize(10);
        assertThat(r.<String>at("$[0].code")).isEqualTo("TECH");
        assertThat(r.<String>at("$[0].name")).isEqualTo("Công nghệ");
        assertThat(r.<List<String>>at("$[*].code")).containsExactly("TECH", "WORK", "TRAVEL", "MUSIC", "MOVIES", "FOOD", "SPORTS", "STUDY", "HEALTH", "GAMES");
    }

    @Test
    @DisplayName("Đổi bộ lọc sau khi đã vào hàng đợi không ảnh hưởng lượt đang chờ (bộ lọc được chụp lúc bấm tìm)")
    void filterIsSnapshotAtJoin() throws Exception {
        var a = account("B1");
        online(a);
        assertThat(status(join(a))).isEqualTo("WAITING");

        assertThat(prefs(a, "matchLower", true, "topics", List.of("FOOD")).status()).isEqualTo(200);

        var row = jdbc.queryForMap("select match_lower, cardinality(topics) as n from match_queue");
        assertThat(row.get("match_lower")).isEqualTo(false);
        assertThat(((Number) row.get("n")).intValue()).isZero();
    }
}

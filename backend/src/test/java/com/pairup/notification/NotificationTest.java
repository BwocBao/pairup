package com.pairup.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.Api;
import com.pairup.support.ChatTestBase;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Màn Thông báo: danh sách, bộ lọc chưa đọc, phân trang theo mã, đánh dấu đã đọc, cách ly giữa người dùng, và các thông báo do kết bạn / cuộc gọi sinh ra. */
class NotificationTest extends ChatTestBase {

    // ------------------------------------------------------------------ hàm hỗ trợ

    private Api.Resp list(Account who, String query) {
        return api.get("/api/notifications" + query, who.accessToken());
    }

    private Api.Resp list(Account who) {
        return list(who, "");
    }

    private Api.Resp markRead(Account who, long id) {
        return api.put("/api/notifications/" + id + "/read", null, who.accessToken());
    }

    private Api.Resp markAllRead(Account who) {
        return api.put("/api/notifications/read-all", null, who.accessToken());
    }

    private List<String> types(Api.Resp r) {
        return r.at("$.items[*].type");
    }

    private List<Number> ids(Api.Resp r) {
        return r.at("$.items[*].id");
    }

    private long friendRequest(Account from, long conv) {
        return api.post("/api/conversations/" + conv + "/friend-request", null, from.accessToken()).status();
    }

    private long friends(Account a, Account b) {
        long conv = openConv(a, b);
        assertThat(api.post("/api/conversations/" + conv + "/friend-request", null, a.accessToken()).status()).isEqualTo(200);
        assertThat(api.post("/api/conversations/" + conv + "/friend-request/accept", null, b.accessToken()).status()).isEqualTo(200);
        jdbc.update("delete from notification");                 // chỉ giữ dữ liệu của phần việc đang thử
        return conv;
    }

    /** Chèn thẳng {@code count} thông báo FRIEND_DECLINED cho {@code who} (mã tăng dần). Trả mã của thông báo đầu và cuối. */
    private long[] insertMany(Account who, Account actor, long conv, int count) {
        long first = 0;
        long last = 0;
        for (int i = 0; i < count; i++) {
            last = jdbc.queryForObject("insert into notification (user_id, type, actor_id, conversation_id) values (?, 'FRIEND_DECLINED', ?, ?) returning id",
                    Long.class, userId(who.email()), userId(actor.email()), conv);
            if (i == 0) {
                first = last;
            }
        }
        return new long[]{first, last};
    }

    // ------------------------------------------------------------------ danh sách

    @Test
    @DisplayName("Chưa có thông báo nào: danh sách rỗng, không còn trang, 0 chưa đọc; chưa đăng nhập thì 401")
    void emptyList() {
        var a = newVerifiedAccount();

        var r = list(a);

        assertThat(r.status()).isEqualTo(200);
        assertThat(types(r)).isEmpty();
        assertThat(r.<Boolean>at("$.hasMore")).isFalse();
        assertThat(((Number) r.at("$.unreadCount")).longValue()).isZero();
        assertThat(api.get("/api/notifications").status()).isEqualTo(401);
        assertThat(api.send("PUT", "/api/notifications/1/read", null, null, java.util.Map.of()).status()).isEqualTo(401);
        assertThat(api.send("PUT", "/api/notifications/read-all", null, null, java.util.Map.of()).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Lời mời kết bạn: người nhận thấy FRIEND_REQUEST kèm người mời và cuộc trò chuyện, chưa xử lý, chưa đọc; người mời không thấy gì")
    void friendRequestAppearsForRecipient() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        String aName = jdbc.queryForObject("select display_name from users where email = ?", String.class, a.email());

        friendRequest(a, conv);

        var r = list(b);
        assertThat(types(r)).containsExactly("FRIEND_REQUEST");
        assertThat(((Number) r.at("$.items[0].actor.id")).longValue()).isEqualTo(userId(a.email()));
        assertThat(r.<String>at("$.items[0].actor.displayName")).isEqualTo(aName);
        assertThat(((Number) r.at("$.items[0].conversationId")).longValue()).isEqualTo(conv);
        assertThat(r.<Boolean>at("$.items[0].resolved")).isFalse();
        assertThat(r.<Boolean>at("$.items[0].read")).isFalse();
        assertThat(r.<String>at("$.items[0].createdAt")).isNotBlank();
        assertThat(((Number) r.at("$.unreadCount")).longValue()).isEqualTo(1);
        assertThat(types(list(a))).isEmpty();
    }

    @Test
    @DisplayName("Chấp nhận: lời mời được đóng (resolved), cả hai có FRIEND_ACCEPTED, và thông báo mới hơn đứng trước")
    void acceptResolvesRequestAndNotifiesBoth() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        friendRequest(a, conv);
        api.post("/api/conversations/" + conv + "/friend-request/accept", null, b.accessToken());

        var forB = list(b);
        assertThat(types(forB)).containsExactly("FRIEND_ACCEPTED", "FRIEND_REQUEST");
        assertThat(forB.<Boolean>at("$.items[1].resolved")).isTrue();
        assertThat(((Number) forB.at("$.items[0].actor.id")).longValue()).isEqualTo(userId(a.email()));
        var forA = list(a);
        assertThat(types(forA)).containsExactly("FRIEND_ACCEPTED");
        assertThat(((Number) forA.at("$.items[0].actor.id")).longValue()).isEqualTo(userId(b.email()));
        assertThat(ids(forB).get(0).longValue()).isGreaterThan(ids(forB).get(1).longValue());
    }

    @Test
    @DisplayName("Từ chối: người mời nhận FRIEND_DECLINED; lời mời của người từ chối được đóng")
    void declineNotifiesRequester() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        friendRequest(a, conv);
        api.post("/api/conversations/" + conv + "/friend-request/decline", null, b.accessToken());

        assertThat(types(list(a))).containsExactly("FRIEND_DECLINED");
        var forB = list(b);
        assertThat(types(forB)).containsExactly("FRIEND_REQUEST");
        assertThat(forB.<Boolean>at("$.items[0].resolved")).isTrue();
    }

    @Test
    @DisplayName("Cuộc gọi lỡ: người được gọi thấy MISSED_CALL kèm người gọi và cuộc trò chuyện (để nút Mời luyện lại gọi lại được)")
    void missedCallAppears() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = friends(a, b);
        String callId = api.post("/api/conversations/" + conv + "/call", null, a.accessToken()).at("$.callId");
        api.post("/api/calls/" + callId + "/end", null, a.accessToken());

        var r = list(b);

        assertThat(types(r)).containsExactly("MISSED_CALL");
        assertThat(((Number) r.at("$.items[0].actor.id")).longValue()).isEqualTo(userId(a.email()));
        assertThat(((Number) r.at("$.items[0].conversationId")).longValue()).isEqualTo(conv);
        assertThat(types(list(a))).isEmpty();
        // nút "Mời luyện lại" = gọi lại bằng cuộc trò chuyện trong thông báo
        long convFromNotification = ((Number) r.at("$.items[0].conversationId")).longValue();
        assertThat(api.post("/api/conversations/" + convFromNotification + "/call", null, b.accessToken()).status()).isEqualTo(201);
    }

    @Test
    @DisplayName("Người gây ra thông báo đã xóa tài khoản: thông báo không gắn cuộc trò chuyện vẫn còn nhưng actor là null; thông báo gắn cuộc trò chuyện bị xóa theo cuộc trò chuyện")
    void actorDeleted() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        friendRequest(a, conv);                                  // gắn với cuộc trò chuyện của a và b
        jdbc.update("insert into notification (user_id, type, actor_id) values (?, 'FRIEND_DECLINED', ?)", userId(b.email()), userId(a.email()));

        jdbc.update("delete from users where email = ?", a.email());

        var r = list(b);
        assertThat(types(r)).containsExactly("FRIEND_DECLINED");
        assertThat(r.<Object>at("$.items[0].actor")).isNull();
        assertThat(r.<Object>at("$.items[0].conversationId")).isNull();
    }

    @Test
    @DisplayName("Mỗi người chỉ thấy thông báo của mình, kể cả khi đoán mã")
    void usersAreIsolated() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var c = newVerifiedAccount();
        long conv = openConv(a, b);
        friendRequest(a, conv);
        long bNotification = ids(list(b)).get(0).longValue();

        assertThat(types(list(c))).isEmpty();
        assertThat(markRead(c, bNotification).status()).isEqualTo(404);
        assertThat(markRead(a, bNotification).status()).isEqualTo(404);
        assertThat(list(b).<Boolean>at("$.items[0].read")).isFalse();
    }

    // ------------------------------------------------------------------ đã đọc

    @Test
    @DisplayName("Đánh dấu một thông báo đã đọc: 204, thông báo thành đã đọc, số chưa đọc giảm 1, KHÔNG đóng lời mời kết bạn; bấm lặp lại vô hại và giữ giờ đọc đầu tiên")
    void markReadIsIdempotent() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        friendRequest(a, conv);
        long id = ids(list(b)).get(0).longValue();

        assertThat(markRead(b, id).status()).isEqualTo(204);

        var r = list(b);
        assertThat(r.<Boolean>at("$.items[0].read")).isTrue();
        assertThat(r.<Boolean>at("$.items[0].resolved")).isFalse();
        assertThat(((Number) r.at("$.unreadCount")).longValue()).isZero();
        Object firstReadAt = jdbc.queryForObject("select read_at from notification where id = ?", java.sql.Timestamp.class, id);
        Thread.sleep(50);
        assertThat(markRead(b, id).status()).isEqualTo(204);
        assertThat(jdbc.queryForObject("select read_at from notification where id = ?", java.sql.Timestamp.class, id)).isEqualTo(firstReadAt);
    }

    @Test
    @DisplayName("Đánh dấu thông báo không tồn tại: 404 NOT_FOUND")
    void markReadUnknownIs404() {
        var a = newVerifiedAccount();

        var r = markRead(a, 987654);

        assertThat(r.status()).isEqualTo(404);
        assertThat(r.code()).isEqualTo("NOT_FOUND");
    }

    @Test
    @DisplayName("Đánh dấu tất cả đã đọc: chỉ của mình, người khác không bị đụng tới; gọi lại vô hại")
    void markAllReadOnlyAffectsMine() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        insertMany(a, b, conv, 4);
        insertMany(b, a, conv, 3);

        assertThat(markAllRead(a).status()).isEqualTo(204);

        assertThat(((Number) list(a).at("$.unreadCount")).longValue()).isZero();
        assertThat(((Number) list(b).at("$.unreadCount")).longValue()).isEqualTo(3);
        assertThat(types(list(a))).hasSize(4);
        assertThat(markAllRead(a).status()).isEqualTo(204);
        assertThat(markAllRead(newVerifiedAccount()).status()).isEqualTo(204);
    }

    @Test
    @DisplayName("Bộ lọc Chưa đọc: chỉ trả cái chưa đọc; đã đọc thì rời khỏi bộ lọc nhưng vẫn ở danh sách đầy đủ; unreadCount không phụ thuộc bộ lọc")
    void unreadFilter() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        long[] range = insertMany(a, b, conv, 5);
        markRead(a, range[1]);
        markRead(a, range[0]);

        var unread = list(a, "?unreadOnly=true");
        var all = list(a);

        assertThat(ids(unread)).hasSize(3);
        assertThat(ids(unread)).doesNotContain(range[0], range[1]);
        assertThat(ids(all)).hasSize(5);
        assertThat(((Number) unread.at("$.unreadCount")).longValue()).isEqualTo(3);
        assertThat(((Number) all.at("$.unreadCount")).longValue()).isEqualTo(3);
        assertThat(((Number) list(a, "?limit=1").at("$.unreadCount")).longValue()).isEqualTo(3);
    }

    // ------------------------------------------------------------------ phân trang

    @Test
    @DisplayName("Phân trang theo mã: trang đầu 30 cái mới nhất, trang sau bằng before = mã cái cuối, không trùng không sót, hết thì hasMore = false")
    void paginationCoversEverythingOnce() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        long[] range = insertMany(a, b, conv, 45);

        var first = list(a);
        assertThat(ids(first)).hasSize(30);
        assertThat(first.<Boolean>at("$.hasMore")).isTrue();
        assertThat(ids(first).get(0).longValue()).isEqualTo(range[1]);
        long lastOfFirst = ids(first).get(29).longValue();

        var second = list(a, "?before=" + lastOfFirst);
        assertThat(ids(second)).hasSize(15);
        assertThat(second.<Boolean>at("$.hasMore")).isFalse();

        List<Number> everything = new ArrayList<>(ids(first));
        everything.addAll(ids(second));
        assertThat(everything).doesNotHaveDuplicates();
        assertThat(everything.stream().map(Number::longValue)).isSortedAccordingTo(java.util.Comparator.reverseOrder());
        assertThat(everything.get(44).longValue()).isEqualTo(range[0]);
    }

    @Test
    @DisplayName("Có thông báo MỚI xuất hiện giữa hai lần tải trang: trang sau không bị lệch (không trùng, không sót) vì phân trang theo mã")
    void paginationStableWhenNewOnesArrive() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        insertMany(a, b, conv, 12);
        var first = list(a, "?limit=5");
        long cursor = ids(first).get(4).longValue();

        insertMany(a, b, conv, 3);                               // 3 thông báo mới tới sau khi tải trang đầu

        var second = list(a, "?limit=5&before=" + cursor);
        assertThat(ids(second)).hasSize(5);
        assertThat(ids(second)).doesNotContainAnyElementsOf(ids(first));
        assertThat(ids(second).stream().map(Number::longValue)).allMatch(id -> id < cursor);
    }

    @Test
    @DisplayName("limit: 1 đến 100 hợp lệ; 0, 101, âm hoặc không phải số là 400 VALIDATION_ERROR")
    void limitValidation() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        insertMany(a, b, openConv(a, b), 3);

        assertThat(ids(list(a, "?limit=1"))).hasSize(1);
        assertThat(list(a, "?limit=1").<Boolean>at("$.hasMore")).isTrue();
        assertThat(list(a, "?limit=100").status()).isEqualTo(200);
        for (String bad : List.of("0", "101", "-3")) {
            var r = list(a, "?limit=" + bad);
            assertThat(r.status()).as("limit=" + bad).isEqualTo(400);
            assertThat(r.code()).isEqualTo("VALIDATION_ERROR");
        }
        assertThat(list(a, "?limit=abc").status()).isEqualTo(400);
        assertThat(list(a, "?before=abc").status()).isEqualTo(400);
        assertThat(list(a, "?unreadOnly=maybe").status()).isEqualTo(400);
    }
}

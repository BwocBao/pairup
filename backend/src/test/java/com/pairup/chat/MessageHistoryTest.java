package com.pairup.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.ChatTestBase;
import com.pairup.support.DmSocket;
import com.pairup.support.Json;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** GET /api/conversations/{id}/messages (lịch sử, cuộn, lấy bù) và POST /api/conversations/{id}/read (đã đọc). */
class MessageHistoryTest extends ChatTestBase {

    private Account a;
    private Account b;
    private long conv;
    private final List<Long> ids = new ArrayList<>();       // mã 12 tin theo thứ tự cũ -> mới

    /** Tạo cuộc trò chuyện A-B với 12 tin xen kẽ A, B (tin 1 cũ nhất, tin 12 mới nhất). */
    private void seed() {
        a = newVerifiedAccount();
        b = newVerifiedAccount();
        conv = openConv(a, b);
        for (int i = 1; i <= 12; i++) {
            long sender = userId(i % 2 == 1 ? a.email() : b.email());
            ids.add(insertMessage(conv, sender, "tin " + i, 100 - i));
        }
    }

    private String url(String query) {
        return "/api/conversations/" + conv + "/messages" + query;
    }

    // ------------------------------------------------------------------ lịch sử

    @Test
    @DisplayName("Không tham số: trang mới nhất, MỚI NHẤT TRƯỚC, mặc định 30 tin nên 12 tin là hết (hasMore = false)")
    void defaultPageNewestFirst() {
        seed();

        var r = api.get(url(""), a.accessToken());

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<List<String>>at("$.messages[*].content")).hasSize(12).first().isEqualTo("tin 12");
        assertThat(r.<List<String>>at("$.messages[*].content")).last().isEqualTo("tin 1");
        assertThat(r.<Boolean>at("$.hasMore")).isFalse();
    }

    @Test
    @DisplayName("limit và hasMore: limit=5 trả 5 tin mới nhất và hasMore = true; limit=12 trả đủ và hasMore = false")
    void limitAndHasMore() {
        seed();

        var five = api.get(url("?limit=5"), a.accessToken());
        var all = api.get(url("?limit=12"), a.accessToken());

        assertThat(five.<List<String>>at("$.messages[*].content")).containsExactly("tin 12", "tin 11", "tin 10", "tin 9", "tin 8");
        assertThat(five.<Boolean>at("$.hasMore")).isTrue();
        assertThat(all.<List<Object>>at("$.messages")).hasSize(12);
        assertThat(all.<Boolean>at("$.hasMore")).isFalse();
    }

    @Test
    @DisplayName("Cuộn lên bằng before: đi hết lịch sử từng trang 5 tin, mỗi tin xuất hiện đúng một lần, không sót không trùng")
    void pagingWithBefore() {
        seed();
        List<String> collected = new ArrayList<>();
        Long before = null;
        int pages = 0;

        while (true) {
            var r = api.get(url("?limit=5" + (before == null ? "" : "&before=" + before)), a.accessToken());
            List<String> page = r.at("$.messages[*].content");
            collected.addAll(page);
            before = ((Number) r.at("$.messages[" + (page.size() - 1) + "].id")).longValue();
            pages++;
            if (!r.<Boolean>at("$.hasMore")) {
                break;
            }
            assertThat(pages).as("tránh lặp vô hạn").isLessThan(10);
        }

        assertThat(pages).isEqualTo(3);
        assertThat(collected).hasSize(12).doesNotHaveDuplicates();
        assertThat(collected.get(0)).isEqualTo("tin 12");
        assertThat(collected.get(11)).isEqualTo("tin 1");
    }

    @Test
    @DisplayName("Lấy bù bằng after: trả các tin MỚI HƠN mốc, CŨ NHẤT TRƯỚC (ghép nối đuôi được ngay)")
    void catchUpWithAfter() {
        seed();

        var r = api.get(url("?after=" + ids.get(8)), a.accessToken());       // đã có tới tin 9

        assertThat(r.<List<String>>at("$.messages[*].content")).containsExactly("tin 10", "tin 11", "tin 12");
        assertThat(r.<Boolean>at("$.hasMore")).isFalse();
    }

    @Test
    @DisplayName("after kèm limit: trang đầu của phần cần bù và hasMore = true; after bằng mã tin mới nhất thì rỗng")
    void catchUpWithLimitAndNothingNew() {
        seed();

        var page = api.get(url("?after=" + ids.get(0) + "&limit=4"), a.accessToken());
        var none = api.get(url("?after=" + ids.get(11)), a.accessToken());

        assertThat(page.<List<String>>at("$.messages[*].content")).containsExactly("tin 2", "tin 3", "tin 4", "tin 5");
        assertThat(page.<Boolean>at("$.hasMore")).isTrue();
        assertThat(none.<List<Object>>at("$.messages")).isEmpty();
        assertThat(none.<Boolean>at("$.hasMore")).isFalse();
    }

    @Test
    @DisplayName("Cả hai bên đều đọc được cùng lịch sử")
    void bothSidesSeeSameHistory() {
        seed();

        var forA = api.get(url(""), a.accessToken());
        var forB = api.get(url(""), b.accessToken());

        assertThat(forB.<List<String>>at("$.messages[*].content")).isEqualTo(forA.<List<String>>at("$.messages[*].content"));
    }

    @Test
    @DisplayName("Tham số sai: limit ngoài 1 đến 100, truyền cả before lẫn after, giá trị không phải số: đều 400")
    void invalidParameters() {
        seed();
        String t = a.accessToken();

        assertThat(api.get(url("?limit=0"), t).status()).isEqualTo(400);
        assertThat(api.get(url("?limit=101"), t).status()).isEqualTo(400);
        assertThat(api.get(url("?limit=-1"), t).status()).isEqualTo(400);
        assertThat(api.get(url("?limit=abc"), t).status()).isEqualTo(400);
        assertThat(api.get(url("?before=5&after=3"), t).status()).isEqualTo(400);
        assertThat(api.get(url("?before=abc"), t).status()).isEqualTo(400);
        assertThat(api.get(url("?limit=100"), t).status()).as("100 là biên hợp lệ").isEqualTo(200);
    }

    @Test
    @DisplayName("Người NGOÀI cuộc trò chuyện, cuộc không tồn tại, mã sai kiểu, chưa đăng nhập: 404 / 404 / 400 / 401 (không lộ nội dung)")
    void accessControl() {
        seed();
        var outsider = newVerifiedAccount();

        var denied = api.get(url(""), outsider.accessToken());

        assertThat(denied.status()).isEqualTo(404);
        assertThat(denied.body()).doesNotContain("tin 1");
        assertThat(api.get("/api/conversations/999999/messages", a.accessToken()).status()).isEqualTo(404);
        assertThat(api.get("/api/conversations/abc/messages", a.accessToken()).status()).isEqualTo(400);
        assertThat(api.get(url("")).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Không lẫn tin giữa các cuộc trò chuyện của cùng một người")
    void noLeakAcrossConversations() {
        seed();
        var c = newVerifiedAccount();
        long ac = openConv(a, c);
        insertMessage(ac, userId(c.email()), "chỉ có ở A-C", 1);

        var r = api.get(url("?limit=100"), a.accessToken());

        assertThat(r.<List<String>>at("$.messages[*].content")).hasSize(12).doesNotContain("chỉ có ở A-C");
    }

    @Test
    @DisplayName("Tin có readAt hiện đúng thời điểm đọc; tin chưa đọc là null")
    void readAtIsExposed() {
        seed();
        jdbc.update("update direct_message set read_at = now() where id = ?", ids.get(11));

        var r = api.get(url("?limit=2"), a.accessToken());

        assertThat(r.<Object>at("$.messages[0].readAt")).isNotNull();
        assertThat(r.<Object>at("$.messages[1].readAt")).isNull();
    }

    // ------------------------------------------------------------------ đã đọc

    @Test
    @DisplayName("Báo đã đọc tới một mốc: chỉ tin CỦA NGƯỜI KIA có mã tới mốc được đánh dấu; tin của chính mình và tin sau mốc không bị đụng")
    void markReadUpToMark() {
        seed();
        // A là người lẻ (tin 1,3,5,...), B là người chẵn. B đọc tới tin 7: các tin lẻ 1,3,5,7 của A được đánh dấu.
        var r = api.post("/api/conversations/" + conv + "/read", Json.of("upToMessageId", ids.get(6)), b.accessToken());

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<Integer>at("$.readCount")).isEqualTo(4);
        var readIds = jdbc.queryForList("select id from direct_message where read_at is not null order by id", Long.class);
        assertThat(readIds).containsExactly(ids.get(0), ids.get(2), ids.get(4), ids.get(6));
    }

    @Test
    @DisplayName("Báo đã đọc lặp lại trả 0; số chưa đọc trong danh sách giảm đúng")
    void markReadIsIdempotentAndUpdatesList() {
        seed();
        assertThat(api.get("/api/conversations", b.accessToken()).<Integer>at("$[0].unreadCount")).isEqualTo(6);

        var first = api.post("/api/conversations/" + conv + "/read", Json.of("upToMessageId", ids.get(11)), b.accessToken());
        var second = api.post("/api/conversations/" + conv + "/read", Json.of("upToMessageId", ids.get(11)), b.accessToken());

        assertThat(first.<Integer>at("$.readCount")).isEqualTo(6);
        assertThat(second.<Integer>at("$.readCount")).isZero();
        assertThat(api.get("/api/conversations", b.accessToken()).<Integer>at("$[0].unreadCount")).isZero();
        assertThat(api.get("/api/conversations", a.accessToken()).<Integer>at("$[0].unreadCount"))
                .as("A vẫn còn 6 tin của B chưa đọc").isEqualTo(6);
    }

    @Test
    @DisplayName("Người gửi báo 'đã đọc' không đánh dấu được tin CỦA CHÍNH MÌNH (readCount 0 với tin của mình)")
    void cannotMarkOwnMessagesRead() {
        a = newVerifiedAccount();
        b = newVerifiedAccount();
        conv = openConv(a, b);
        long mine = insertMessage(conv, userId(a.email()), "tin của A", 1);

        var r = api.post("/api/conversations/" + conv + "/read", Json.of("upToMessageId", mine), a.accessToken());

        assertThat(r.<Integer>at("$.readCount")).isZero();
        assertThat(jdbc.queryForObject("select read_at is null from direct_message where id = ?", Boolean.class, mine)).isTrue();
    }

    @Test
    @DisplayName("Báo đã đọc: thiếu hoặc sai mốc 400; người ngoài 404; chưa đăng nhập 401; không đánh dấu gì khi bị từ chối")
    void markReadValidationAndAccess() {
        seed();
        var outsider = newVerifiedAccount();
        String path = "/api/conversations/" + conv + "/read";

        assertThat(api.post(path, "{}", b.accessToken()).status()).isEqualTo(400);
        assertThat(api.post(path, Json.of("upToMessageId", 0), b.accessToken()).status()).isEqualTo(400);
        assertThat(api.post(path, Json.of("upToMessageId", -3), b.accessToken()).status()).isEqualTo(400);
        assertThat(api.post(path, Json.of("upToMessageId", "abc"), b.accessToken()).status()).isEqualTo(400);
        assertThat(api.post(path, Json.of("upToMessageId", ids.get(11)), outsider.accessToken()).status()).isEqualTo(404);
        assertThat(api.post(path, Json.of("upToMessageId", ids.get(11))).status()).isEqualTo(401);
        assertThat(jdbc.queryForObject("select count(*) from direct_message where read_at is not null", Integer.class)).isZero();
    }

    @Test
    @DisplayName("Mốc lớn hơn mọi tin vẫn được (đánh dấu hết); mốc rất lớn không gây lỗi")
    void markReadWithHugeMark() {
        seed();

        var r = api.post("/api/conversations/" + conv + "/read", Json.of("upToMessageId", Long.MAX_VALUE), b.accessToken());

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<Integer>at("$.readCount")).isEqualTo(6);
    }

    @Test
    @DisplayName("Luồng đầy đủ qua WebSocket rồi REST: gửi tin, người nhận mở lịch sử và báo đã đọc, người gửi thấy readAt trong lịch sử")
    void endToEnd() throws Exception {
        a = newVerifiedAccount();
        b = newVerifiedAccount();
        conv = openConv(a, b);
        DmSocket sockA = dmSocket(a);
        sockA.send(conv, "e2e-1", "Chào B");
        long msgId = ((Number) com.jayway.jsonpath.JsonPath.read(sockA.awaitEvent("ACK", WAIT), "$.message.id")).longValue();

        var listB = api.get("/api/conversations", b.accessToken());
        assertThat(listB.<Integer>at("$[0].unreadCount")).isEqualTo(1);
        assertThat(listB.<String>at("$[0].lastMessage.content")).isEqualTo("Chào B");
        api.post("/api/conversations/" + conv + "/read", Json.of("upToMessageId", msgId), b.accessToken());

        var historyA = api.get(url(""), a.accessToken());
        assertThat(historyA.<Object>at("$.messages[0].readAt")).isNotNull();
        assertThat(api.get("/api/conversations", b.accessToken()).<Integer>at("$[0].unreadCount")).isZero();
    }
}

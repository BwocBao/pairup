package com.pairup.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.chat.service.ConversationService;
import com.pairup.support.Api;
import com.pairup.support.ChatTestBase;
import com.pairup.support.Json;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;

/** POST /api/conversations (đường tạm mở cuộc trò chuyện) và GET /api/conversations (màn Tin nhắn). */
class ConversationTest extends ChatTestBase {

    @Autowired ConversationService conversationService;

    private Api.Resp open(Account me, long otherId) {
        return api.post("/api/conversations", Json.of("userId", otherId), me.accessToken());
    }

    // ------------------------------------------------------------------ mở

    @Test
    @DisplayName("Mở lần đầu: 201 và tóm tắt; mở lại 200 cùng mã; người kia mở lại cũng ra đúng cuộc trò chuyện đó; CSDL chỉ có một dòng")
    void openCreatesThenIsIdempotent() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long idA = userId(a.email());
        long idB = userId(b.email());

        var first = open(a, idB);
        var again = open(a, idB);
        var fromB = open(b, idA);

        assertThat(first.status()).isEqualTo(201);
        assertThat(again.status()).isEqualTo(200);
        assertThat(fromB.status()).isEqualTo(200);
        assertThat(again.<Integer>at("$.id")).isEqualTo(first.<Integer>at("$.id"));
        assertThat(fromB.<Integer>at("$.id")).isEqualTo(first.<Integer>at("$.id"));
        assertThat(jdbc.queryForObject("select count(*) from conversation", Integer.class)).isEqualTo(1);
        var row = jdbc.queryForMap("select user_a_id, user_b_id, pair_key from conversation");
        assertThat(((Number) row.get("user_a_id")).longValue()).isEqualTo(Math.min(idA, idB));
        assertThat(((Number) row.get("user_b_id")).longValue()).isEqualTo(Math.max(idA, idB));
        assertThat(row.get("pair_key")).isEqualTo(Math.min(idA, idB) + ":" + Math.max(idA, idB));
    }

    @Test
    @DisplayName("Tóm tắt khi mới mở: người kia (tên, ảnh), chưa có tin, 0 chưa đọc, chưa là bạn, không chặn; mỗi bên thấy ĐÚNG người kia")
    void openedSummaryShape() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();

        var fromA = open(a, userId(b.email()));
        var fromB = open(b, userId(a.email()));

        assertThat(fromA.<Integer>at("$.peer.id").longValue()).isEqualTo(userId(b.email()));
        assertThat(fromA.<String>at("$.peer.displayName")).isEqualTo("Ten Test");
        assertThat(fromA.<Object>at("$.peer.avatarUrl")).isNull();
        assertThat(fromA.<Object>at("$.lastMessage")).isNull();
        assertThat(fromA.<Integer>at("$.unreadCount")).isZero();
        assertThat(fromA.<String>at("$.friendStatus")).isEqualTo("NONE");
        assertThat(fromA.<String>at("$.blockStatus")).isEqualTo("NONE");
        assertThat(fromB.<Integer>at("$.peer.id").longValue()).isEqualTo(userId(a.email()));
    }

    @Test
    @DisplayName("Tự nhắn cho chính mình, mã lạ, mã sai kiểu: 400; người không tồn tại, chưa xác nhận email, bị khóa: đều 404 (không phân biệt)")
    void invalidTargets() {
        var a = newVerifiedAccount();
        long unverified = insertUser("chua-xac-nhan@test.com", "ACTIVE", false);
        long banned = insertUser("bi-khoa@test.com", "BANNED", true);

        assertThat(open(a, userId(a.email())).status()).as("tự nhắn mình").isEqualTo(400);
        assertThat(open(a, 0).status()).isEqualTo(400);
        assertThat(open(a, -5).status()).isEqualTo(400);
        assertThat(api.post("/api/conversations", Json.of("userId", "abc"), a.accessToken()).status()).isEqualTo(400);
        assertThat(api.post("/api/conversations", "{}", a.accessToken()).status()).isEqualTo(400);
        assertThat(open(a, 999_999L).status()).as("không tồn tại").isEqualTo(404);
        assertThat(open(a, unverified).status()).as("chưa xác nhận email").isEqualTo(404);
        assertThat(open(a, banned).status()).as("bị khóa").isEqualTo(404);
        assertThat(jdbc.queryForObject("select count(*) from conversation", Integer.class)).isZero();
    }

    @Test
    @DisplayName("Chưa đăng nhập: 401")
    void requiresLogin() {
        assertThat(api.post("/api/conversations", Json.of("userId", 1)).status()).isEqualTo(401);
        assertThat(api.get("/api/conversations").status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Đường tạm bị TẮT (mặc định khi chạy thật): 403 FEATURE_DISABLED và không tạo gì")
    void disabledByDefaultFlag() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        ReflectionTestUtils.setField(conversationService, "devCreateEnabled", false);
        try {
            var r = open(a, userId(b.email()));

            assertThat(r.status()).isEqualTo(403);
            assertThat(r.code()).isEqualTo("FEATURE_DISABLED");
            assertThat(jdbc.queryForObject("select count(*) from conversation", Integer.class)).isZero();
        } finally {
            ReflectionTestUtils.setField(conversationService, "devCreateEnabled", true);
        }
    }

    @Test
    @DisplayName("8 yêu cầu mở CÙNG LÚC (cả hai chiều): đúng một cuộc trò chuyện, đúng một yêu cầu nhận 201, không lỗi 500")
    void concurrentOpenCreatesOne() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Api.Resp>> jobs = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                boolean fromA = i % 2 == 0;
                jobs.add(() -> fromA ? open(a, userId(b.email())) : open(b, userId(a.email())));
            }
            List<Integer> statuses = new ArrayList<>();
            for (Future<Api.Resp> f : pool.invokeAll(jobs)) {
                statuses.add(f.get().status());
            }

            assertThat(statuses).as("mã trạng thái: %s", statuses).allMatch(s -> s == 200 || s == 201);
            assertThat(statuses.stream().filter(s -> s == 201).count()).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from conversation", Integer.class)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("Giới hạn: mở tối đa 30 cuộc trò chuyện mỗi giờ; lần 31 bị 429")
    void createRateLimit() {
        var a = newVerifiedAccount();
        List<Integer> statuses = new ArrayList<>();
        for (int i = 0; i < 31; i++) {
            long other = insertUser("lan-" + i + "@test.com", "ACTIVE", true);
            statuses.add(open(a, other).status());
        }

        assertThat(statuses.subList(0, 30)).containsOnly(201);
        assertThat(statuses.get(30)).isEqualTo(429);
    }

    // ------------------------------------------------------------------ danh sách

    @Test
    @DisplayName("Chưa có cuộc trò chuyện nào: danh sách rỗng")
    void emptyList() {
        var a = newVerifiedAccount();

        var r = api.get("/api/conversations", a.accessToken());

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<List<Object>>at("$")).isEmpty();
    }

    @Test
    @DisplayName("Danh sách chỉ có cuộc trò chuyện CỦA MÌNH; cuộc trò chuyện của người khác không lọt vào")
    void listOnlyOwn() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var c = newVerifiedAccount();
        var d = newVerifiedAccount();
        long ab = openConv(a, b);
        openConv(c, d);

        var forA = api.get("/api/conversations", a.accessToken());
        var forD = api.get("/api/conversations", d.accessToken());

        assertThat(forA.<List<Integer>>at("$[*].id")).containsExactly((int) ab);
        assertThat(forD.<List<Integer>>at("$[*].id")).hasSize(1).doesNotContain((int) ab);
    }

    @Test
    @DisplayName("Sắp theo hoạt động mới nhất lên đầu (cuộc chưa có tin tính theo lúc tạo); có tin cuối và số chưa đọc đúng")
    void listOrderLastMessageAndUnread() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var c = newVerifiedAccount();
        var d = newVerifiedAccount();
        long ab = openConv(a, b);
        long ac = openConv(a, c);
        long ad = openConv(a, d);
        long idA = userId(a.email());
        insertMessage(ab, userId(b.email()), "cũ từ B", 30);
        insertMessage(ab, userId(b.email()), "mới từ B", 20);
        insertMessage(ac, userId(c.email()), "từ C", 5);
        insertMessage(ac, idA, "mình trả lời C", 2);          // tin của chính mình không tính chưa đọc
        jdbc.update("update conversation set created_at = now() - interval '10 minutes' where id = ?", ad);   // D chưa có tin, tạo 10 phút trước

        var r = api.get("/api/conversations", a.accessToken());

        assertThat(r.<List<Integer>>at("$[*].id")).as("C (tin 2 phút trước), D (chưa có tin, tạo 10 phút trước), B (tin 20 phút trước)")
                .containsExactly((int) ac, (int) ad, (int) ab);
        assertThat(r.<String>at("$[0].lastMessage.content")).isEqualTo("mình trả lời C");
        assertThat(r.<Integer>at("$[0].unreadCount")).as("C: một tin chưa đọc của C").isEqualTo(1);
        assertThat(r.<Object>at("$[1].lastMessage")).isNull();
        assertThat(r.<Integer>at("$[1].unreadCount")).isZero();
        assertThat(r.<String>at("$[2].lastMessage.content")).isEqualTo("mới từ B");
        assertThat(r.<Integer>at("$[2].unreadCount")).as("B: hai tin chưa đọc").isEqualTo(2);
    }

    @Test
    @DisplayName("Tin đã đọc không tính vào số chưa đọc")
    void readMessagesAreNotUnread() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        long first = insertMessage(conv, userId(b.email()), "một", 10);
        insertMessage(conv, userId(b.email()), "hai", 9);
        jdbc.update("update direct_message set read_at = now() where id = ?", first);

        var r = api.get("/api/conversations", a.accessToken());

        assertThat(r.<Integer>at("$[0].unreadCount")).isEqualTo(1);
    }

    @Test
    @DisplayName("Người kia hiện đúng tên và ảnh đại diện mới nhất")
    void peerShowsNameAndAvatar() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        openConv(a, b);
        api.put("/api/users/me", Json.of("displayName", "Trần Bình"), b.accessToken());
        jdbc.update("update users set avatar_url = 'https://img.test/b.jpg' where email = ?", b.email());

        var r = api.get("/api/conversations", a.accessToken());

        assertThat(r.<String>at("$[0].peer.displayName")).isEqualTo("Trần Bình");
        assertThat(r.<String>at("$[0].peer.avatarUrl")).isEqualTo("https://img.test/b.jpg");
        assertThat(r.body()).as("không lộ email hay thông tin nhạy cảm của người kia")
                .doesNotContain(b.email()).doesNotContainIgnoringCase("password");
    }

    @Test
    @DisplayName("Trạng thái bạn bè trong CSDL được đổi đúng sang góc nhìn của từng người (chuẩn bị cho chức năng kết bạn)")
    void friendStatusPerspective() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);

        jdbc.update("update conversation set friend_status = 'REQUESTED', requested_by = ? where id = ?", userId(a.email()), conv);
        assertThat(api.get("/api/conversations", a.accessToken()).<String>at("$[0].friendStatus")).isEqualTo("REQUEST_SENT");
        assertThat(api.get("/api/conversations", b.accessToken()).<String>at("$[0].friendStatus")).isEqualTo("REQUEST_RECEIVED");

        jdbc.update("update conversation set friend_status = 'FRIENDS', requested_by = null where id = ?", conv);
        assertThat(api.get("/api/conversations", a.accessToken()).<String>at("$[0].friendStatus")).isEqualTo("FRIENDS");
        assertThat(api.get("/api/conversations", b.accessToken()).<String>at("$[0].friendStatus")).isEqualTo("FRIENDS");
    }

    @Test
    @DisplayName("Xóa tài khoản thì cuộc trò chuyện và tin nhắn xóa theo (CASCADE), người kia không còn thấy")
    void deletingUserCascades() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        insertMessage(conv, userId(b.email()), "sắp mất", 1);

        jdbc.update("delete from users where email = ?", b.email());

        assertThat(jdbc.queryForObject("select count(*) from conversation", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from direct_message", Integer.class)).isZero();
        assertThat(api.get("/api/conversations", a.accessToken()).<List<Object>>at("$")).isEmpty();
    }

    @Test
    @DisplayName("Ràng buộc CSDL: không thể có hai cuộc trò chuyện cùng cặp, hay cặp sai thứ tự (chốt chặn cuối ngoài code)")
    void databaseConstraints() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long idA = Math.min(userId(a.email()), userId(b.email()));
        long idB = Math.max(userId(a.email()), userId(b.email()));
        jdbc.update("insert into conversation (user_a_id, user_b_id, pair_key) values (?, ?, ?)", idA, idB, idA + ":" + idB);

        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> jdbc.update("insert into conversation (user_a_id, user_b_id, pair_key) values (?, ?, ?)", idA, idB, idA + ":" + idB));
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> jdbc.update("insert into conversation (user_a_id, user_b_id, pair_key) values (?, ?, ?)", idB, idA, "x:y"));
    }
}

package com.pairup.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.ChatTestBase;
import com.pairup.support.Json;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** GET /api/conversations (màn Tin nhắn). Cuộc trò chuyện được dựng bằng SQL (openConv): đường API tạo trực tiếp đã bỏ, chỉ ghép cặp mới tạo. */
class ConversationTest extends ChatTestBase {

    // ------------------------------------------------------------------ dạng một dòng của danh sách

    @Test
    @DisplayName("Dòng của cuộc trò chuyện mới: người kia (tên, ảnh), chưa có tin, 0 chưa đọc, chưa là bạn, không chặn; mỗi bên thấy ĐÚNG người kia")
    void freshConversationShape() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);

        var fromA = api.get("/api/conversations", a.accessToken());
        var fromB = api.get("/api/conversations", b.accessToken());

        assertThat(fromA.<Integer>at("$[0].id").longValue()).isEqualTo(conv);
        assertThat(fromA.<Integer>at("$[0].peer.id").longValue()).isEqualTo(userId(b.email()));
        assertThat(fromA.<String>at("$[0].peer.displayName")).isEqualTo("Ten Test");
        assertThat(fromA.<Object>at("$[0].peer.avatarUrl")).isNull();
        assertThat(fromA.<Object>at("$[0].lastMessage")).isNull();
        assertThat(fromA.<Integer>at("$[0].unreadCount")).isZero();
        assertThat(fromA.<String>at("$[0].friendStatus")).isEqualTo("NONE");
        assertThat(fromA.<String>at("$[0].blockStatus")).isEqualTo("NONE");
        assertThat(fromB.<Integer>at("$[0].peer.id").longValue()).isEqualTo(userId(a.email()));
    }

    @Test
    @DisplayName("Chưa đăng nhập: 401; đường API tạo cuộc trò chuyện trực tiếp đã bỏ (POST /api/conversations không còn)")
    void requiresLoginAndNoDirectCreate() {
        var a = newVerifiedAccount();
        assertThat(api.get("/api/conversations").status()).isEqualTo(401);
        assertThat(api.post("/api/conversations", Json.of("userId", 1)).status()).isEqualTo(401);
        assertThat(api.post("/api/conversations", Json.of("userId", 1), a.accessToken()).status()).as("không còn đường tạo trực tiếp").isIn(404, 405);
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

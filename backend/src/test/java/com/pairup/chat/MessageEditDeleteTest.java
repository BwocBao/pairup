package com.pairup.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.pairup.support.Api;
import com.pairup.support.ChatTestBase;
import com.pairup.support.DmSocket;
import com.pairup.support.Json;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Sửa tin chữ và thu hồi tin (PUT và DELETE /api/conversations/{id}/messages/{messageId}): chỉ người gửi, thời hạn sửa 15 phút, báo cho cả hai người trên mọi thiết bị,
 * bản gốc chỉ nằm ở CSDL (admin), thu hồi xóa thật trừ khi người kia đã báo cáo người gửi.
 */
class MessageEditDeleteTest extends ChatTestBase {

    private Api.Resp edit(Account who, long conv, long messageId, String content) {
        return api.put("/api/conversations/" + conv + "/messages/" + messageId, Json.of("content", content), who.accessToken());
    }

    private Api.Resp del(Account who, long conv, long messageId) {
        return api.delete("/api/conversations/" + conv + "/messages/" + messageId, who.accessToken());
    }

    private Api.Resp history(Account who, long conv) {
        return api.get("/api/conversations/" + conv + "/messages", who.accessToken());
    }

    private static boolean none(DmSocket s, String type) throws InterruptedException {
        return s.awaitEvent(type, Duration.ofMillis(700)) == null;
    }

    /** Một tin ảnh dựng bằng SQL (có ảnh trên kho ảnh giả khi {@code stored}), để thử sửa và thu hồi tin ảnh. */
    private long insertImage(long conv, long senderId, String name) {
        images.upload(name, new byte[] {1, 2, 3});
        return jdbc.queryForObject("insert into direct_message (conversation_id, sender_id, content, client_msg_id, type, image_url, image_name)"
                + " values (?, ?, '', ?, 'IMAGE', ?, ?) returning id", Long.class, conv, senderId, "img-" + name.replace('/', '-'), "https://img.test/" + name + ".jpg", name);
    }

    private void report(Account reporter, Account reported, long conv) {
        jdbc.update("insert into report (reporter_id, reported_id, conversation_id, reason) values (?, ?, ?, 'INSULT')",
                userId(reporter.email()), userId(reported.email()), conv);
    }

    // ------------------------------------------------------------------ sửa

    @Test
    @DisplayName("Sửa tin: trả tin mới có editedAt; CẢ HAI người, mọi thiết bị (kể cả máy khác của người sửa) nhận MESSAGE_EDITED; lịch sử hiện bản mới; bản gốc chỉ ở CSDL và giữ nguyên qua nhiều lần sửa")
    void editReachesEveryDevice() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        long id = insertMessage(conv, userId(a.email()), "Helo wrold", 1);
        DmSocket sockA = dmSocket(a);
        DmSocket sockA2 = dmSocket(a);
        DmSocket sockB = dmSocket(b);

        var r = edit(a, conv, id, "  Hello world  ");

        assertThat(r.status()).as(r.body()).isEqualTo(200);
        assertThat(r.<String>at("$.content")).isEqualTo("Hello world");
        assertThat(r.<String>at("$.editedAt")).isNotBlank();
        assertThat(r.<Boolean>at("$.deleted")).isFalse();
        assertThat(r.<String>at("$.type")).isEqualTo("TEXT");
        for (DmSocket s : new DmSocket[] {sockB, sockA, sockA2}) {
            String e = s.awaitEvent("MESSAGE_EDITED", WAIT);
            assertThat(e).as("mọi thiết bị của cả hai người đều được báo").isNotNull();
            assertThat(JsonPath.<Number>read(e, "$.message.id").longValue()).isEqualTo(id);
            assertThat(JsonPath.<String>read(e, "$.message.content")).isEqualTo("Hello world");
            assertThat(JsonPath.<String>read(e, "$.message.editedAt")).isNotBlank();
            assertThat(JsonPath.<Number>read(e, "$.conversationId").longValue()).isEqualTo(conv);
        }

        assertThat(edit(a, conv, id, "Hello world, again").status()).isEqualTo(200);
        var row = jdbc.queryForMap("select content, original_content, edited_at from direct_message where id = ?", id);
        assertThat(row.get("content")).isEqualTo("Hello world, again");
        assertThat(row.get("original_content")).as("giữ bản GỐC, không phải bản giữa").isEqualTo("Helo wrold");
        assertThat(row.get("edited_at")).isNotNull();

        var seenByB = history(b, conv);
        assertThat(seenByB.<String>at("$.messages[0].content")).isEqualTo("Hello world, again");
        assertThat(seenByB.<String>at("$.messages[0].editedAt")).isNotBlank();
        assertThat(seenByB.body()).as("người dùng không bao giờ thấy bản gốc").doesNotContain("Helo wrold");
        assertThat(r.body()).doesNotContain("Helo wrold");
    }

    @Test
    @DisplayName("Sửa thành đúng nội dung hiện tại: không làm gì (không đánh dấu đã chỉnh sửa, không báo ai)")
    void editToSameContentIsNoop() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        long id = insertMessage(conv, userId(a.email()), "Same text", 1);
        DmSocket sockB = dmSocket(b);

        var r = edit(a, conv, id, " Same text ");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<Object>at("$.editedAt")).isNull();
        assertThat(none(sockB, "MESSAGE_EDITED")).isTrue();
        assertThat(jdbc.queryForObject("select edited_at is null and original_content is null from direct_message where id = ?", Boolean.class, id)).isTrue();
    }

    @Test
    @DisplayName("Sửa sai hình thức: nội dung rỗng, toàn khoảng trắng, quá 1000 ký tự, có ký tự NUL đều 400 VALIDATION_ERROR và tin không đổi")
    void editValidation() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        long id = insertMessage(conv, userId(a.email()), "Keep me", 1);

        for (String bad : new String[] {"", "    ", "x".repeat(1001), "bad\u0000text"}) {
            var r = edit(a, conv, id, bad);
            assertThat(r.status()).as("nội dung %d ký tự", bad.length()).isEqualTo(400);
            assertThat(r.code()).isEqualTo("VALIDATION_ERROR");
        }
        assertThat(api.put("/api/conversations/" + conv + "/messages/" + id, "{}", a.accessToken()).status()).as("thiếu content").isEqualTo(400);
        assertThat(edit(a, conv, id, "x".repeat(1000)).status()).as("đúng 1000 ký tự được nhận").isEqualTo(200);
        assertThat(jdbc.queryForObject("select original_content from direct_message where id = ?", String.class, id)).isEqualTo("Keep me");
    }

    @Test
    @DisplayName("Quy tắc sửa: tin của người kia 403 NOT_SENDER; tin không có hoặc của cuộc trò chuyện khác 404; người ngoài cuộc trò chuyện 404; chưa đăng nhập 401")
    void editOwnershipRules() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var stranger = newVerifiedAccount();
        long conv = openConv(a, b);
        long other = openConv(b, stranger);
        long mine = insertMessage(conv, userId(a.email()), "mine", 1);
        long theirs = insertMessage(conv, userId(b.email()), "theirs", 1);
        long inOther = insertMessage(other, userId(b.email()), "elsewhere", 1);

        var notMine = edit(a, conv, theirs, "hijack");
        assertThat(notMine.status()).isEqualTo(403);
        assertThat(notMine.code()).isEqualTo("NOT_SENDER");
        assertThat(edit(a, conv, 999_999, "x").status()).isEqualTo(404);
        var wrongConversation = edit(b, conv, inOther, "x");
        assertThat(wrongConversation.status()).as("mã tin của cuộc trò chuyện khác không dùng được").isEqualTo(404);
        assertThat(wrongConversation.code()).isEqualTo("NOT_FOUND");
        assertThat(edit(stranger, conv, mine, "x").status()).isEqualTo(404);
        assertThat(api.put("/api/conversations/" + conv + "/messages/" + mine, Json.of("content", "x"), null).status()).isEqualTo(401);
        assertThat(jdbc.queryForObject("select content from direct_message where id = ?", String.class, theirs)).isEqualTo("theirs");
        assertThat(jdbc.queryForObject("select content from direct_message where id = ?", String.class, mine)).isEqualTo("mine");
    }

    @Test
    @DisplayName("Thời hạn sửa 15 phút: tin 14 phút trước còn sửa được, tin 16 phút trước 409 EDIT_WINDOW_PASSED và không đổi")
    void editWindow() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        long recent = insertMessage(conv, userId(a.email()), "recent", 14);
        long old = insertMessage(conv, userId(a.email()), "old", 16);

        assertThat(edit(a, conv, recent, "recent fixed").status()).isEqualTo(200);
        var late = edit(a, conv, old, "old fixed");
        assertThat(late.status()).isEqualTo(409);
        assertThat(late.code()).isEqualTo("EDIT_WINDOW_PASSED");
        assertThat(jdbc.queryForObject("select content from direct_message where id = ?", String.class, old)).isEqualTo("old");
        assertThat(jdbc.queryForObject("select edited_at is null from direct_message where id = ?", Boolean.class, old)).isTrue();
    }

    @Test
    @DisplayName("Không sửa được: tin đã thu hồi 409 MESSAGE_DELETED, tin ảnh 409 NOT_EDITABLE, đang chặn nhau 403 BLOCKED")
    void editNotAllowed() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        long deleted = insertMessage(conv, userId(a.email()), "gone", 1);
        long photo = insertImage(conv, userId(a.email()), "chat/" + conv + "/p1");
        long text = insertMessage(conv, userId(a.email()), "text", 1);
        assertThat(del(a, conv, deleted).status()).isEqualTo(200);

        var afterDelete = edit(a, conv, deleted, "revive");
        assertThat(afterDelete.status()).isEqualTo(409);
        assertThat(afterDelete.code()).isEqualTo("MESSAGE_DELETED");
        var image = edit(a, conv, photo, "caption");
        assertThat(image.status()).isEqualTo(409);
        assertThat(image.code()).isEqualTo("NOT_EDITABLE");

        assertThat(api.post("/api/conversations/" + conv + "/block", null, b.accessToken()).status()).isIn(200, 204);
        var blocked = edit(a, conv, text, "edited while blocked");
        assertThat(blocked.status()).isEqualTo(403);
        assertThat(blocked.code()).isEqualTo("BLOCKED");
        assertThat(jdbc.queryForObject("select content from direct_message where id = ?", String.class, text)).isEqualTo("text");
    }

    // ------------------------------------------------------------------ thu hồi

    @Test
    @DisplayName("Thu hồi tin chữ: trả tin đã thu hồi (không còn nội dung), cả hai người mọi thiết bị nhận MESSAGE_DELETED, CSDL xóa thật nội dung và bản gốc, lịch sử giữ chỗ tin, gọi lại vô hại không báo lại")
    void deleteWipesAndNotifies() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        long id = insertMessage(conv, userId(a.email()), "Secret words", 2);
        assertThat(edit(a, conv, id, "Secret words edited").status()).isEqualTo(200);
        DmSocket sockA = dmSocket(a);
        DmSocket sockB = dmSocket(b);

        var r = del(a, conv, id);

        assertThat(r.status()).as(r.body()).isEqualTo(200);
        assertThat(r.<Boolean>at("$.deleted")).isTrue();
        assertThat(r.<String>at("$.content")).isEmpty();
        assertThat(r.<Number>at("$.id").longValue()).isEqualTo(id);
        for (DmSocket s : new DmSocket[] {sockA, sockB}) {
            String e = s.awaitEvent("MESSAGE_DELETED", WAIT);
            assertThat(e).isNotNull();
            assertThat(JsonPath.<Boolean>read(e, "$.message.deleted")).isTrue();
            assertThat(JsonPath.<String>read(e, "$.message.content")).isEmpty();
            assertThat(JsonPath.<Number>read(e, "$.message.id").longValue()).isEqualTo(id);
        }
        var row = jdbc.queryForMap("select content, original_content, deleted_at from direct_message where id = ?", id);
        assertThat(row.get("content")).isEqualTo("");
        assertThat(row.get("original_content")).as("bản gốc cũng bị xóa thật").isNull();
        assertThat(row.get("deleted_at")).isNotNull();

        var seenByB = history(b, conv);
        assertThat(seenByB.<Boolean>at("$.messages[0].deleted")).as("giữ chỗ tin trong lịch sử").isTrue();
        assertThat(seenByB.<String>at("$.messages[0].content")).isEmpty();
        assertThat(del(a, conv, id).status()).as("gọi lại vô hại").isEqualTo(200);
        assertThat(none(sockB, "MESSAGE_DELETED")).as("không báo lại").isTrue();
    }

    @Test
    @DisplayName("Thu hồi khi người kia đã báo cáo mình: người dùng không thấy gì nữa nhưng CSDL GIỮ nội dung và bản gốc làm bằng chứng cho admin")
    void deleteKeepsEvidenceWhenReported() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        long id = insertMessage(conv, userId(a.email()), "You are stupid", 5);
        assertThat(edit(a, conv, id, "You are not smart").status()).isEqualTo(200);
        report(b, a, conv);

        var r = del(a, conv, id);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<Boolean>at("$.deleted")).isTrue();
        assertThat(r.<String>at("$.content")).as("người dùng không bao giờ nhận lại nội dung").isEmpty();
        var row = jdbc.queryForMap("select content, original_content, deleted_at from direct_message where id = ?", id);
        assertThat(row.get("content")).isEqualTo("You are not smart");
        assertThat(row.get("original_content")).isEqualTo("You are stupid");
        assertThat(row.get("deleted_at")).isNotNull();
        assertThat(history(a, conv).body()).doesNotContain("stupid").doesNotContain("not smart");
        assertThat(history(b, conv).body()).doesNotContain("stupid").doesNotContain("not smart");
        assertThat(api.get("/api/conversations", b.accessToken()).body()).doesNotContain("stupid").doesNotContain("not smart");
    }

    @Test
    @DisplayName("Báo cáo của người KHÁC (không phải người kia trong cuộc trò chuyện) không làm giữ tin: vẫn xóa thật")
    void unrelatedReportDoesNotKeepMessage() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var other = newVerifiedAccount();
        long conv = openConv(a, b);
        long otherConv = openConv(a, other);
        report(other, a, otherConv);                    // người khác báo cáo a, không liên quan tới b
        long id = insertMessage(conv, userId(a.email()), "plain message", 1);

        assertThat(del(a, conv, id).status()).isEqualTo(200);

        assertThat(jdbc.queryForObject("select content from direct_message where id = ?", String.class, id)).isEmpty();
    }

    @Test
    @DisplayName("Tin đã thu hồi không tính vào số tin chưa đọc, và danh sách cuộc trò chuyện trả tin cuối ở dạng đã thu hồi")
    void deletedMessageIsNotUnread() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        insertMessage(conv, userId(a.email()), "first", 3);
        long second = insertMessage(conv, userId(a.email()), "second", 2);
        assertThat(api.get("/api/conversations", b.accessToken()).<Number>at("$[0].unreadCount").longValue()).isEqualTo(2);

        assertThat(del(a, conv, second).status()).isEqualTo(200);

        var list = api.get("/api/conversations", b.accessToken());
        assertThat(list.<Number>at("$[0].unreadCount").longValue()).isEqualTo(1);
        assertThat(list.<Boolean>at("$[0].lastMessage.deleted")).isTrue();
        assertThat(list.<String>at("$[0].lastMessage.content")).isEmpty();
    }

    @Test
    @DisplayName("Quy tắc thu hồi: tin của người kia 403 NOT_SENDER, tin không có 404, người ngoài 404, chưa đăng nhập 401; thu hồi được cả khi đang chặn nhau")
    void deleteRules() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var stranger = newVerifiedAccount();
        long conv = openConv(a, b);
        long mine = insertMessage(conv, userId(a.email()), "mine", 1);
        long theirs = insertMessage(conv, userId(b.email()), "theirs", 1);

        var notMine = del(a, conv, theirs);
        assertThat(notMine.status()).isEqualTo(403);
        assertThat(notMine.code()).isEqualTo("NOT_SENDER");
        assertThat(del(a, conv, 999_999).status()).isEqualTo(404);
        assertThat(del(stranger, conv, mine).status()).isEqualTo(404);
        assertThat(api.delete("/api/conversations/" + conv + "/messages/" + mine, null).status()).isEqualTo(401);
        assertThat(jdbc.queryForObject("select deleted_at is null from direct_message where id = ?", Boolean.class, theirs)).isTrue();

        assertThat(api.post("/api/conversations/" + conv + "/block", null, b.accessToken()).status()).isIn(200, 204);
        assertThat(del(a, conv, mine).status()).as("thu hồi tin của mình vẫn được khi bị chặn").isEqualTo(200);
    }

    // ------------------------------------------------------------------ thu hồi tin ảnh

    @Test
    @DisplayName("Thu hồi tin ảnh: xóa ảnh trên kho ảnh rồi xóa thật đường dẫn trong CSDL; người dùng không còn thấy imageUrl")
    void deleteImageRemovesFromStorage() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        String name = "chat/" + conv + "/photo1";
        long id = insertImage(conv, userId(a.email()), name);
        assertThat(images.get(name)).isNotNull();

        var r = del(a, conv, id);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<Boolean>at("$.deleted")).isTrue();
        assertThat(r.<Object>at("$.imageUrl")).isNull();
        assertThat(images.deletes()).containsExactly(name);
        assertThat(images.get(name)).isNull();
        var row = jdbc.queryForMap("select image_url, image_name from direct_message where id = ?", id);
        assertThat(row.get("image_url")).isNull();
        assertThat(row.get("image_name")).isNull();
        assertThat(history(b, conv).body()).doesNotContain("img.test");
    }

    @Test
    @DisplayName("Thu hồi tin ảnh khi người kia đã báo cáo mình: ảnh GIỮ trên kho ảnh và trong CSDL cho admin, người dùng không thấy")
    void deleteImageKeepsEvidenceWhenReported() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        String name = "chat/" + conv + "/evidence";
        long id = insertImage(conv, userId(a.email()), name);
        report(b, a, conv);

        var r = del(a, conv, id);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<Object>at("$.imageUrl")).isNull();
        assertThat(images.deletes()).as("không xóa ảnh khỏi kho ảnh").isEmpty();
        assertThat(images.get(name)).isNotNull();
        assertThat(jdbc.queryForObject("select image_url from direct_message where id = ?", String.class, id)).contains(name);
        assertThat(history(b, conv).body()).doesNotContain("img.test");
    }

    @Test
    @DisplayName("Kho ảnh lỗi khi thu hồi tin ảnh: 502 MESSAGE_DELETE_FAILED, tin còn nguyên (chưa thu hồi) và thu hồi lại được khi kho ảnh chạy lại")
    void deleteImageStorageFailure() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        String name = "chat/" + conv + "/flaky";
        long id = insertImage(conv, userId(a.email()), name);
        images.setFailing(true);

        var failed = del(a, conv, id);

        assertThat(failed.status()).isEqualTo(502);
        assertThat(failed.code()).isEqualTo("MESSAGE_DELETE_FAILED");
        assertThat(jdbc.queryForObject("select deleted_at is null and image_url is not null from direct_message where id = ?", Boolean.class, id)).isTrue();

        images.setFailing(false);
        assertThat(del(a, conv, id).status()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select deleted_at is not null and image_url is null from direct_message where id = ?", Boolean.class, id)).isTrue();
    }
}

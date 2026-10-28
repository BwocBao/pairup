package com.pairup.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.pairup.support.ChatTestBase;
import com.pairup.support.DmSocket;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Chặn và bỏ chặn: POST /api/conversations/{id}/block và /unblock, và tác dụng của chúng lên việc nhắn tin. */
class ChatBlockTest extends ChatTestBase {

    private int block(Account who, long conv) {
        return api.post("/api/conversations/" + conv + "/block", null, who.accessToken()).status();
    }

    private int unblock(Account who, long conv) {
        return api.post("/api/conversations/" + conv + "/unblock", null, who.accessToken()).status();
    }

    private String blockStatusFor(Account who) {
        return api.get("/api/conversations", who.accessToken()).at("$[0].blockStatus");
    }

    private String errorCode(DmSocket s) throws InterruptedException {
        String error = s.awaitError(WAIT);
        return error == null ? null : JsonPath.read(error, "$.code");
    }

    @Test
    @DisplayName("A chặn B: A thấy BLOCKED_BY_ME, B thấy BLOCKED_ME; chặn lặp lại vẫn 204 và chỉ một dòng trong CSDL")
    void blockStatusesAndIdempotence() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);

        assertThat(block(a, conv)).isEqualTo(204);
        assertThat(block(a, conv)).isEqualTo(204);

        assertThat(blockStatusFor(a)).isEqualTo("BLOCKED_BY_ME");
        assertThat(blockStatusFor(b)).isEqualTo("BLOCKED_ME");
        assertThat(jdbc.queryForObject("select count(*) from blocked_user", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("Bị chặn thì CẢ HAI CHIỀU không gửi được: lỗi BLOCKED, không lưu tin, không ai nhận")
    void blockedBothDirectionsCannotSend() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sockA = dmSocket(a);
        DmSocket sockB = dmSocket(b);
        block(a, conv);

        sockA.send(conv, "a-1", "A gửi khi đã chặn B");
        sockB.send(conv, "b-1", "B gửi khi bị A chặn");

        assertThat(errorCode(sockA)).isEqualTo("BLOCKED");
        assertThat(errorCode(sockB)).isEqualTo("BLOCKED");
        assertThat(jdbc.queryForObject("select count(*) from direct_message", Integer.class)).isZero();
        assertThat(sockA.drainEvents(QUIET)).isEmpty();
        assertThat(sockB.drainEvents(QUIET)).isEmpty();
    }

    @Test
    @DisplayName("Bỏ chặn thì nhắn lại được và trạng thái về NONE")
    void unblockRestoresMessaging() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sockA = dmSocket(a);
        DmSocket sockB = dmSocket(b);
        block(a, conv);

        assertThat(unblock(a, conv)).isEqualTo(204);

        assertThat(blockStatusFor(a)).isEqualTo("NONE");
        assertThat(blockStatusFor(b)).isEqualTo("NONE");
        sockB.send(conv, "b-1", "B nhắn lại được");
        assertThat(sockB.awaitEvent("ACK", WAIT)).isNotNull();
        assertThat(sockA.awaitEvent("MESSAGE", WAIT)).isNotNull();
    }

    @Test
    @DisplayName("Chặn đã gửi sẵn: tin nhắn gửi SAU khi bị chặn không đến, nhưng tin CŨ vẫn còn trong lịch sử của cả hai")
    void blockKeepsOldHistory() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        insertMessage(conv, userId(a.email()), "tin trước khi chặn", 5);
        block(b, conv);

        var forA = api.get("/api/conversations/" + conv + "/messages", a.accessToken());
        var forB = api.get("/api/conversations/" + conv + "/messages", b.accessToken());

        assertThat(forA.<List<String>>at("$.messages[*].content")).containsExactly("tin trước khi chặn");
        assertThat(forB.<List<String>>at("$.messages[*].content")).containsExactly("tin trước khi chặn");
    }

    @Test
    @DisplayName("Hai người cùng chặn nhau: A bỏ chặn thì vẫn bị chặn (vì B còn chặn A); B cũng bỏ thì mới nhắn được")
    void mutualBlocks() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sockA = dmSocket(a);
        block(a, conv);
        block(b, conv);

        unblock(a, conv);

        assertThat(blockStatusFor(a)).as("A bỏ chặn nhưng B còn chặn A").isEqualTo("BLOCKED_ME");
        assertThat(blockStatusFor(b)).isEqualTo("BLOCKED_BY_ME");
        sockA.send(conv, "a-1", "vẫn bị chặn");
        assertThat(errorCode(sockA)).isEqualTo("BLOCKED");

        unblock(b, conv);
        sockA.send(conv, "a-2", "giờ nhắn được");
        assertThat(sockA.awaitEvent("ACK", WAIT)).isNotNull();
    }

    @Test
    @DisplayName("Bỏ chặn khi chưa chặn vẫn 204; chặn không đổi quan hệ bạn bè trong CSDL")
    void unblockWithoutBlockAndFriendshipUntouched() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        jdbc.update("update conversation set friend_status = 'FRIENDS', friends_since = now() where id = ?", conv);

        assertThat(unblock(a, conv)).isEqualTo(204);
        block(a, conv);

        assertThat(jdbc.queryForObject("select friend_status from conversation where id = ?", String.class, conv)).isEqualTo("FRIENDS");
        assertThat(api.get("/api/conversations", a.accessToken()).<String>at("$[0].friendStatus")).isEqualTo("FRIENDS");
    }

    @Test
    @DisplayName("Người NGOÀI không chặn hay bỏ chặn được cuộc trò chuyện của người khác (404) và không tạo dòng chặn nào")
    void outsiderCannotBlock() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var outsider = newVerifiedAccount();
        long conv = openConv(a, b);

        assertThat(block(outsider, conv)).isEqualTo(404);
        assertThat(unblock(outsider, conv)).isEqualTo(404);
        assertThat(jdbc.queryForObject("select count(*) from blocked_user", Integer.class)).isZero();
    }

    @Test
    @DisplayName("Cuộc trò chuyện không tồn tại: 404; chưa đăng nhập: 401")
    void blockEdgeCases() {
        var a = newVerifiedAccount();

        assertThat(block(a, 999_999L)).isEqualTo(404);
        assertThat(api.post("/api/conversations/1/block", null).status()).isEqualTo(401);
        assertThat(api.post("/api/conversations/abc/block", null, a.accessToken()).status()).isEqualTo(400);
    }

    @Test
    @DisplayName("Chặn chỉ ảnh hưởng cuộc trò chuyện với đúng người đó, không ảnh hưởng người khác")
    void blockIsPerPeer() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var c = newVerifiedAccount();
        long ab = openConv(a, b);
        long ac = openConv(a, c);
        DmSocket sockA = dmSocket(a);
        DmSocket sockC = dmSocket(c);
        block(a, ab);

        sockA.send(ac, "ac-1", "vẫn nhắn C được");

        assertThat(sockA.awaitEvent("ACK", WAIT)).isNotNull();
        assertThat(sockC.awaitEvent("MESSAGE", WAIT)).isNotNull();
    }

    @Test
    @DisplayName("Ràng buộc CSDL: không tự chặn chính mình")
    void cannotBlockSelfInDatabase() {
        var a = newVerifiedAccount();
        long id = userId(a.email());

        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> jdbc.update("insert into blocked_user (blocker_id, blocked_id) values (?, ?)", id, id));
    }
}

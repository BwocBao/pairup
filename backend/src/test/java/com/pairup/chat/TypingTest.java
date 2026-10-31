package com.pairup.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.pairup.support.ChatTestBase;
import com.pairup.support.DmSocket;
import com.pairup.support.Json;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Báo "đang nhập" qua WebSocket: /app/dm/typing gửi, /user/queue/dm nhận sự kiện TYPING. Chỉ tức thời, không lưu gì. */
class TypingTest extends ChatTestBase {

    private void typing(DmSocket who, Object conversationId) throws Exception {
        who.raw().sendTo("/app/dm/typing", Json.of("conversationId", conversationId));
    }

    @Test
    @DisplayName("Đang nhập: người kia nhận TYPING kèm cuộc trò chuyện và người đang nhập; người đang nhập không nhận lại; không lưu gì vào CSDL")
    void peerReceivesTyping() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sa = dmSocket(a);
        DmSocket sb = dmSocket(b);

        typing(sa, conv);

        String e = sb.awaitEvent("TYPING", WAIT);
        assertThat(e).isNotNull();
        assertThat(JsonPath.<Integer>read(e, "$.conversationId").longValue()).isEqualTo(conv);
        assertThat(JsonPath.<Integer>read(e, "$.typingUserId").longValue()).isEqualTo(userId(a.email()));
        assertThat(sa.awaitEvent("TYPING", QUIET)).as("người đang nhập không nhận lại").isNull();
        assertThat(jdbc.queryForObject("select count(*) from direct_message", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select last_message_at is null from conversation", Boolean.class)).isTrue();
    }

    @Test
    @DisplayName("Đang bị chặn thì TYPING bị bỏ qua, không báo lỗi cho ai")
    void blockedTypingIsDropped() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sa = dmSocket(a);
        DmSocket sb = dmSocket(b);
        assertThat(api.post("/api/conversations/" + conv + "/block", null, b.accessToken()).status()).isIn(200, 204);

        typing(sa, conv);

        assertThat(sb.awaitEvent("TYPING", QUIET)).isNull();
        assertThat(sa.awaitError(QUIET)).isNull();
    }

    @Test
    @DisplayName("Không thuộc cuộc trò chuyện thì NOT_FOUND ở /user/queue/errors và người kia không nhận gì; thiếu conversationId thì VALIDATION_ERROR")
    void strangerAndInvalidTyping() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var x = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sa = dmSocket(a);
        DmSocket sx = dmSocket(x);

        typing(sx, conv);
        String err = sx.awaitError(WAIT);
        assertThat(err).isNotNull();
        assertThat(JsonPath.<String>read(err, "$.code")).isEqualTo("NOT_FOUND");
        assertThat(sa.awaitEvent("TYPING", QUIET)).isNull();

        sx.raw().sendTo("/app/dm/typing", "{}");
        String err2 = sx.awaitError(WAIT);
        assertThat(err2).isNotNull();
        assertThat(JsonPath.<String>read(err2, "$.code")).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    @DisplayName("Gửi dồn quá giới hạn (20 lần mỗi 10 giây): phần dư bị bỏ im lặng, không báo lỗi, người đang nhập vẫn gửi tin bình thường")
    void typingIsRateLimitedSilently() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sa = dmSocket(a);
        DmSocket sb = dmSocket(b);

        for (int i = 0; i < 30; i++) {
            typing(sa, conv);
        }

        int received = 0;
        while (sb.awaitEvent("TYPING", QUIET) != null) {
            received++;
        }
        assertThat(received).isBetween(1, 20);
        assertThat(sa.awaitError(QUIET)).as("không báo lỗi quá nhanh").isNull();
        sa.send(conv, "after-typing-1", "still can send");
        assertThat(sa.awaitEvent("ACK", WAIT)).isNotNull();
    }
}

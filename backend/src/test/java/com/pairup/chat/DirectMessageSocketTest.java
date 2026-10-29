package com.pairup.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import com.pairup.support.ChatTestBase;
import com.pairup.support.DmSocket;
import com.pairup.support.Json;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Gửi và nhận tin nhắn riêng qua WebSocket (/app/dm/send và /user/queue/dm), dùng khung STOMP thuần như app thật. */
class DirectMessageSocketTest extends ChatTestBase {

    private static long num(String json, String path) {
        return JsonPath.<Number>read(json, path).longValue();
    }

    private static String str(String json, String path) {
        return JsonPath.read(json, path);
    }

    // ------------------------------------------------------------------ gửi và nhận

    @Test
    @DisplayName("A gửi: A nhận ACK (có mã và giờ chính thức), B nhận MESSAGE giống hệt; tin được lưu và cuộc trò chuyện cập nhật tin mới nhất")
    void sendDeliversToPeerAndAcksSender() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sockA = dmSocket(a);
        DmSocket sockB = dmSocket(b);

        sockA.send(conv, "m-1", "Hello B");

        String ack = sockA.awaitEvent("ACK", WAIT);
        String msg = sockB.awaitEvent("MESSAGE", WAIT);
        assertThat(ack).as("ACK cho người gửi").isNotNull();
        assertThat(msg).as("MESSAGE cho người nhận").isNotNull();
        assertThat(str(ack, "$.message.content")).isEqualTo("Hello B");
        assertThat(str(ack, "$.message.clientMsgId")).isEqualTo("m-1");
        assertThat(num(ack, "$.message.senderId")).isEqualTo(userId(a.email()));
        assertThat(num(ack, "$.message.conversationId")).isEqualTo(conv);
        assertThat(str(ack, "$.message.createdAt")).isNotBlank();
        assertThat(JsonPath.<Object>read(ack, "$.message.readAt")).isNull();
        assertThat(num(msg, "$.message.id")).isEqualTo(num(ack, "$.message.id"));
        assertThat(str(msg, "$.message.content")).isEqualTo("Hello B");

        assertThat(jdbc.queryForObject("select count(*) from direct_message", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select last_message_at is not null from conversation where id = ?", Boolean.class, conv)).isTrue();
    }

    @Test
    @DisplayName("Người gửi KHÔNG nhận MESSAGE cho tin của chính mình (chỉ ACK); người nhận không nhận ACK")
    void eventTypesAreRightForEachSide() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sockA = dmSocket(a);
        DmSocket sockB = dmSocket(b);

        sockA.send(conv, "m-1", "one");

        assertThat(sockA.awaitEvent("ACK", WAIT)).isNotNull();
        assertThat(sockB.awaitEvent("MESSAGE", WAIT)).isNotNull();
        assertThat(sockA.drainEvents(QUIET)).as("A không nhận thêm gì").isEmpty();
        assertThat(sockB.drainEvents(QUIET)).as("B không nhận thêm gì").isEmpty();
    }

    @Test
    @DisplayName("Nhắn qua lại hai chiều: B trả lời thì A nhận MESSAGE; mã tin tăng dần")
    void conversationWorksBothWays() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sockA = dmSocket(a);
        DmSocket sockB = dmSocket(b);

        sockA.send(conv, "a-1", "Hi");
        sockB.awaitEvent("MESSAGE", WAIT);
        sockB.send(conv, "b-1", "Hello");

        String reply = sockA.awaitEvent("MESSAGE", WAIT);
        assertThat(reply).isNotNull();
        assertThat(str(reply, "$.message.content")).isEqualTo("Hello");
        assertThat(num(reply, "$.message.senderId")).isEqualTo(userId(b.email()));
        var ids = jdbc.queryForList("select id from direct_message order by id", Long.class);
        assertThat(ids).hasSize(2).isSorted();
    }

    @Test
    @DisplayName("Nội dung: cắt khoảng trắng hai đầu, giữ nguyên tiếng Việt, emoji và xuống dòng")
    void contentIsTrimmedAndUnicodeKept() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sockA = dmSocket(a);
        DmSocket sockB = dmSocket(b);

        sockA.send(conv, "m-1", "   Xin chào 👋\nBạn khỏe không?  ");

        String msg = sockB.awaitEvent("MESSAGE", WAIT);
        assertThat(str(msg, "$.message.content")).isEqualTo("Xin chào 👋\nBạn khỏe không?");
    }

    @Test
    @DisplayName("Đúng 1000 ký tự thì được")
    void maxLengthAccepted() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sockA = dmSocket(a);

        sockA.send(conv, "m-1", "x".repeat(1000));

        assertThat(sockA.awaitEvent("ACK", WAIT)).isNotNull();
    }

    // ------------------------------------------------------------------ gửi trùng

    @Test
    @DisplayName("Gửi LẠI cùng clientMsgId: A nhận ACK lại cùng một mã tin, B chỉ nhận MỘT lần, CSDL chỉ có một tin")
    void duplicateClientMsgIdIsIdempotent() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sockA = dmSocket(a);
        DmSocket sockB = dmSocket(b);

        sockA.send(conv, "same-id", "Hello");
        String firstAck = sockA.awaitEvent("ACK", WAIT);
        sockA.send(conv, "same-id", "Hello");
        String secondAck = sockA.awaitEvent("ACK", WAIT);

        assertThat(secondAck).as("gửi lại vẫn được ACK").isNotNull();
        assertThat(num(secondAck, "$.message.id")).isEqualTo(num(firstAck, "$.message.id"));
        assertThat(sockB.awaitEvent("MESSAGE", WAIT)).isNotNull();
        assertThat(sockB.drainEvents(QUIET)).as("B không nhận lần thứ hai").isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from direct_message", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("4 kết nối cùng gửi CÙNG MỘT clientMsgId cùng lúc: chỉ một tin trong CSDL, người nhận nhận đúng một lần, không lỗi")
    void concurrentSameClientMsgId() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        List<DmSocket> senders = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            senders.add(dmSocket(a));
        }
        DmSocket sockB = dmSocket(b);

        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Callable<Void>> jobs = new ArrayList<>();
            for (DmSocket s : senders) {
                jobs.add(() -> {
                    s.send(conv, "race-id", "chỉ một tin");
                    return null;
                });
            }
            for (Future<Void> f : pool.invokeAll(jobs)) {
                f.get();
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(sockB.awaitEvent("MESSAGE", WAIT)).isNotNull();
        assertThat(sockB.drainEvents(QUIET)).as("không có tin thứ hai").isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from direct_message", Integer.class)).isEqualTo(1);
        for (DmSocket s : senders) {
            assertThat(s.drainErrors(QUIET)).as("không ai nhận lỗi").isEmpty();
        }
    }

    @Test
    @DisplayName("Dùng lại clientMsgId ở cuộc trò chuyện KHÁC: lỗi CLIENT_MSG_ID_REUSED (kèm clientMsgId), không tạo tin mới")
    void reusedClientMsgIdInAnotherConversation() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var c = newVerifiedAccount();
        long ab = openConv(a, b);
        long ac = openConv(a, c);
        DmSocket sockA = dmSocket(a);

        sockA.send(ab, "dup-id", "tin 1");
        sockA.awaitEvent("ACK", WAIT);
        sockA.send(ac, "dup-id", "tin 2");

        String error = sockA.awaitError(WAIT);
        assertThat(error).isNotNull();
        assertThat(str(error, "$.code")).isEqualTo("CLIENT_MSG_ID_REUSED");
        assertThat(str(error, "$.details.clientMsgId")).isEqualTo("dup-id");
        assertThat(jdbc.queryForObject("select count(*) from direct_message", Integer.class)).isEqualTo(1);
    }

    // ------------------------------------------------------------------ nội dung sai

    static Stream<Arguments> invalidSends() {
        return Stream.of(
                Arguments.of("nội dung rỗng", "m-1", ""),
                Arguments.of("toàn khoảng trắng", "m-2", "   \n  "),
                Arguments.of("quá 1000 ký tự", "m-3", "x".repeat(1001)),
                Arguments.of("chứa ký tự NUL", "m-4", "xin\u0000chào"),
                Arguments.of("clientMsgId có dấu cách", "co dau cach", "ok"),
                Arguments.of("clientMsgId quá 40 ký tự", "x".repeat(41), "ok"),
                Arguments.of("clientMsgId có ký tự lạ", "id;drop", "ok"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidSends")
    @DisplayName("Tin sai hình thức: lỗi VALIDATION_ERROR báo riêng cho người gửi, không lưu gì, KẾT NỐI GIỮ NGUYÊN và tin đúng sau đó vẫn gửi được")
    void invalidContentRejected(String name, String clientMsgId, String content) throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sockA = dmSocket(a);
        DmSocket sockB = dmSocket(b);

        sockA.send(conv, clientMsgId, content);

        String error = sockA.awaitError(WAIT);
        assertThat(error).as("phải có lỗi").isNotNull();
        assertThat(str(error, "$.code")).isEqualTo("VALIDATION_ERROR");
        assertThat(jdbc.queryForObject("select count(*) from direct_message", Integer.class)).isZero();
        assertThat(sockB.drainEvents(QUIET)).isEmpty();
        assertThat(sockA.raw().isOpen()).isTrue();

        sockA.send(conv, "ok-1", "tin đúng");
        assertThat(sockA.awaitEvent("ACK", WAIT)).isNotNull();
    }

    @Test
    @DisplayName("Thiếu conversationId hoặc clientMsgId: VALIDATION_ERROR")
    void missingFields() throws Exception {
        var a = newVerifiedAccount();
        DmSocket sockA = dmSocket(a);

        sockA.raw().sendTo("/app/dm/send", Json.of("clientMsgId", "m-1", "content", "xin chào"));
        assertThat(str(sockA.awaitError(WAIT), "$.code")).isEqualTo("VALIDATION_ERROR");

        sockA.raw().sendTo("/app/dm/send", Json.of("conversationId", 1, "content", "xin chào"));
        assertThat(str(sockA.awaitError(WAIT), "$.code")).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    @DisplayName("JSON hỏng hoặc sai kiểu: BAD_MESSAGE, kết nối giữ nguyên")
    void malformedPayload() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sockA = dmSocket(a);

        sockA.raw().sendTo("/app/dm/send", "{khong phai json");
        assertThat(str(sockA.awaitError(WAIT), "$.code")).isEqualTo("BAD_MESSAGE");
        sockA.raw().sendTo("/app/dm/send", "{\"conversationId\":\"abc\",\"clientMsgId\":\"m\",\"content\":\"x\"}");
        assertThat(str(sockA.awaitError(WAIT), "$.code")).isEqualTo("BAD_MESSAGE");

        sockA.send(conv, "m-1", "vẫn gửi được");
        assertThat(sockA.awaitEvent("ACK", WAIT)).isNotNull();
    }

    // ------------------------------------------------------------------ quyền

    @Test
    @DisplayName("Người NGOÀI cuộc trò chuyện gửi vào: lỗi NOT_FOUND, không lưu gì, hai người trong cuộc không nhận gì")
    void outsiderCannotSend() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var outsider = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sockA = dmSocket(a);
        DmSocket sockB = dmSocket(b);
        DmSocket sockOut = dmSocket(outsider);

        sockOut.send(conv, "evil-1", "tin giả mạo");

        String error = sockOut.awaitError(WAIT);
        assertThat(error).isNotNull();
        assertThat(str(error, "$.code")).isEqualTo("NOT_FOUND");
        assertThat(str(error, "$.details.clientMsgId")).isEqualTo("evil-1");
        assertThat(jdbc.queryForObject("select count(*) from direct_message", Integer.class)).isZero();
        assertThat(sockA.drainEvents(QUIET)).isEmpty();
        assertThat(sockB.drainEvents(QUIET)).isEmpty();
    }

    @Test
    @DisplayName("Cuộc trò chuyện không tồn tại: NOT_FOUND")
    void unknownConversation() throws Exception {
        DmSocket sockA = dmSocket(newVerifiedAccount());

        sockA.send(999_999L, "m-1", "xin chào");

        assertThat(str(sockA.awaitError(WAIT), "$.code")).isEqualTo("NOT_FOUND");
    }

    @Test
    @DisplayName("Mạo danh: nội dung gửi kèm senderId/fromUserId của người khác bị BỎ QUA, người gửi luôn là chủ kết nối")
    void senderCannotBeSpoofed() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sockA = dmSocket(a);
        DmSocket sockB = dmSocket(b);

        sockA.raw().sendTo("/app/dm/send", Json.of("conversationId", conv, "clientMsgId", "spoof-1", "content", "tôi là B",
                "senderId", userId(b.email()), "fromUserId", userId(b.email())));

        String msg = sockB.awaitEvent("MESSAGE", WAIT);
        assertThat(msg).isNotNull();
        assertThat(num(msg, "$.message.senderId")).isEqualTo(userId(a.email()));
        assertThat(jdbc.queryForObject("select sender_id from direct_message", Long.class)).isEqualTo(userId(a.email()));
    }

    @Test
    @DisplayName("Người thứ ba đang kết nối không nhận được tin của hai người kia")
    void thirdPartyReceivesNothing() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        var c = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sockA = dmSocket(a);
        DmSocket sockC = dmSocket(c);

        sockA.send(conv, "m-1", "riêng tư");
        sockA.awaitEvent("ACK", WAIT);

        assertThat(sockC.drainEvents(QUIET)).isEmpty();
    }

    // ------------------------------------------------------------------ giới hạn tần suất

    @Test
    @DisplayName("Gửi 21 tin trong 10 giây (giới hạn 20): đúng một tin bị TOO_MANY_REQUESTS (kèm clientMsgId của nó), đúng 20 tin được lưu; kết nối giữ nguyên")
    void sendRateLimit() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sockA = dmSocket(a);

        for (int i = 1; i <= 21; i++) {
            sockA.send(conv, "burst-" + i, "tin " + i);
        }

        // Các tin được xử lý SONG SONG (nhóm luồng ws-msg-) nên không đoán trước được tin nào là tin thứ 21 mà bộ đếm từ chối;
        // chỉ chắc chắn: đúng một tin bị từ chối, và 20 tin còn lại được lưu.
        String error = sockA.awaitError(WAIT);
        assertThat(error).isNotNull();
        assertThat(str(error, "$.code")).isEqualTo("TOO_MANY_REQUESTS");
        assertThat(str(error, "$.details.clientMsgId")).matches("burst-([1-9]|1[0-9]|2[01])");
        await().atMost(WAIT).untilAsserted(() ->
                assertThat(jdbc.queryForObject("select count(*) from direct_message", Integer.class)).isEqualTo(20));
        assertThat(sockA.awaitError(QUIET)).as("không có lỗi thứ hai").isNull();
        assertThat(jdbc.queryForObject("select count(*) from direct_message where client_msg_id = ?", Integer.class,
                str(error, "$.details.clientMsgId"))).as("tin bị từ chối không được lưu").isZero();
        assertThat(sockA.raw().isOpen()).isTrue();
    }

    // ------------------------------------------------------------------ nhiều thiết bị

    @Test
    @DisplayName("Người gửi có hai thiết bị: máy còn lại cũng nhận ACK của tin vừa gửi; người nhận vẫn chỉ nhận một lần")
    void senderSecondDeviceSeesOwnMessage() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket phone = dmSocket(a);
        DmSocket laptop = dmSocket(login(a, "Laptop"));
        DmSocket sockB = dmSocket(b);

        phone.send(conv, "from-phone", "gửi từ điện thoại");

        assertThat(phone.awaitEvent("ACK", WAIT)).isNotNull();
        String onLaptop = laptop.awaitEvent("ACK", WAIT);
        assertThat(onLaptop).as("laptop thấy tin mình gửi từ máy khác").isNotNull();
        assertThat(str(onLaptop, "$.message.clientMsgId")).isEqualTo("from-phone");
        assertThat(sockB.awaitEvent("MESSAGE", WAIT)).isNotNull();
        assertThat(sockB.drainEvents(QUIET)).isEmpty();
    }

    @Test
    @DisplayName("Người nhận có hai thiết bị: cả hai cùng nhận MESSAGE")
    void recipientBothDevicesReceive() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sockA = dmSocket(a);
        DmSocket phone = dmSocket(b);
        DmSocket laptop = dmSocket(login(b, "Laptop"));

        sockA.send(conv, "m-1", "gửi cho cả hai máy");

        assertThat(phone.awaitEvent("MESSAGE", WAIT)).isNotNull();
        assertThat(laptop.awaitEvent("MESSAGE", WAIT)).isNotNull();
    }

    // ------------------------------------------------------------------ mất kết nối và lấy bù

    @Test
    @DisplayName("Người nhận ĐANG OFFLINE: tin vẫn được lưu; khi nối lại lấy bù bằng API (after=mốc) đủ tin, đúng thứ tự, rồi nhận tin mới trực tiếp")
    void offlineRecipientCatchesUp() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sockA = dmSocket(a);

        for (int i = 1; i <= 3; i++) {
            sockA.send(conv, "off-" + i, "tin " + i);
            sockA.awaitEvent("ACK", WAIT);
        }

        var catchUp = api.get("/api/conversations/" + conv + "/messages?after=0", b.accessToken());
        assertThat(catchUp.status()).isEqualTo(200);
        assertThat(catchUp.<List<String>>at("$.messages[*].content")).containsExactly("tin 1", "tin 2", "tin 3");
        long lastSeen = ((Number) catchUp.at("$.messages[2].id")).longValue();

        DmSocket sockB = dmSocket(b);
        assertThat(sockB.drainEvents(QUIET)).as("tin gửi lúc offline không được đẩy lại").isEmpty();
        sockA.send(conv, "off-4", "tin 4");
        String live = sockB.awaitEvent("MESSAGE", WAIT);
        assertThat(str(live, "$.message.content")).isEqualTo("tin 4");

        var after = api.get("/api/conversations/" + conv + "/messages?after=" + lastSeen, b.accessToken());
        assertThat(after.<List<String>>at("$.messages[*].content")).containsExactly("tin 4");
    }

    @Test
    @DisplayName("Gửi khi chưa đăng ký kênh nhận vẫn lưu và đến được người nhận (ACK có thể lỡ, lấy lại bằng lịch sử)")
    void sendWithoutSubscribingStillStores() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        var bareA = wsConnect(a.accessToken());
        DmSocket sockB = dmSocket(b);

        bareA.sendTo("/app/dm/send", Json.of("conversationId", conv, "clientMsgId", "bare-1", "content", "không đăng ký kênh"));

        assertThat(sockB.awaitEvent("MESSAGE", WAIT)).isNotNull();
        assertThat(jdbc.queryForObject("select count(*) from direct_message", Integer.class)).isEqualTo(1);
    }

    // ------------------------------------------------------------------ đồng thời

    @Test
    @DisplayName("Hai người cùng gửi 15 tin cùng lúc: đủ 30 tin, mã không trùng, mỗi bên nhận đủ 15 tin của bên kia, mốc 'tin mới nhất' đúng")
    void concurrentSendersLoseNothing() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sockA = dmSocket(a);
        DmSocket sockB = dmSocket(b);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> fa = pool.submit(() -> {
                for (int i = 1; i <= 15; i++) {
                    sockA.send(conv, "a-" + i, "từ A " + i);
                }
                return null;
            });
            Future<?> fb = pool.submit(() -> {
                for (int i = 1; i <= 15; i++) {
                    sockB.send(conv, "b-" + i, "từ B " + i);
                }
                return null;
            });
            fa.get();
            fb.get();
        } finally {
            pool.shutdownNow();
        }

        Set<String> aGot = new HashSet<>();
        Set<String> bGot = new HashSet<>();
        for (int i = 0; i < 15; i++) {
            aGot.add(str(sockA.awaitEvent("MESSAGE", WAIT), "$.message.clientMsgId"));
            bGot.add(str(sockB.awaitEvent("MESSAGE", WAIT), "$.message.clientMsgId"));
        }
        assertThat(aGot).hasSize(15).allMatch(id -> id.startsWith("b-"));
        assertThat(bGot).hasSize(15).allMatch(id -> id.startsWith("a-"));
        assertThat(jdbc.queryForObject("select count(*) from direct_message", Integer.class)).isEqualTo(30);
        assertThat(jdbc.queryForObject("select count(distinct id) from direct_message", Integer.class)).isEqualTo(30);
        assertThat(jdbc.queryForObject("select last_message_at = (select max(created_at) from direct_message)"
                + " from conversation where id = ?", Boolean.class, conv)).isTrue();
    }

    // ------------------------------------------------------------------ sự kiện đã đọc

    @Test
    @DisplayName("B báo đã đọc: A nhận sự kiện READ (readerId, upToMessageId); báo lại thì không gửi sự kiện nữa")
    void readEventIsPushedToSender() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        DmSocket sockA = dmSocket(a);
        DmSocket sockB = dmSocket(b);
        sockA.send(conv, "m-1", "đọc giúp");
        long msgId = num(sockA.awaitEvent("ACK", WAIT), "$.message.id");
        sockB.awaitEvent("MESSAGE", WAIT);

        var r = api.post("/api/conversations/" + conv + "/read", Json.of("upToMessageId", msgId), b.accessToken());

        assertThat(r.status()).isEqualTo(200);
        String read = sockA.awaitEvent("READ", WAIT);
        assertThat(read).isNotNull();
        assertThat(num(read, "$.readerId")).isEqualTo(userId(b.email()));
        assertThat(num(read, "$.upToMessageId")).isEqualTo(msgId);
        assertThat(num(read, "$.conversationId")).isEqualTo(conv);

        api.post("/api/conversations/" + conv + "/read", Json.of("upToMessageId", msgId), b.accessToken());
        assertThat(sockA.drainEvents(QUIET)).as("báo lại không đẩy lại").isEmpty();
    }
}

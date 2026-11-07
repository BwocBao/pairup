package com.pairup.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.IntegrationTest;
import com.pairup.support.RawStomp;
import com.pairup.support.TokenForge;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Value;

/** Xác thực và phân quyền trên WebSocket: ai được kết nối, ai được nghe/gửi tới kênh nào. Dùng khung STOMP thuần như app thật. */
class WebSocketAuthTest extends IntegrationTest {

    private static final Duration WAIT = Duration.ofSeconds(5);
    private static final Duration QUIET = Duration.ofMillis(700);

    @Value("${pairup.jwt.secret}") String secret;

    /** Khẳng định server trả khung ERROR với đúng mã lỗi rồi ĐÓNG kết nối. */
    private void assertRejected(RawStomp.Frame reply, RawStomp socket, String expectedCode) throws Exception {
        assertThat(reply).as("phải nhận được khung trả lời").isNotNull();
        assertThat(reply.command()).isEqualTo("ERROR");
        assertThat(reply.header("message")).isEqualTo(expectedCode);
        assertThat(socket.awaitClose(WAIT)).as("kết nối phải bị đóng sau ERROR").isNotNull();
    }

    // ------------------------------------------------------------------ kết nối hợp lệ

    @Test
    @DisplayName("Token hợp lệ: nhận CONNECTED, thỏa thuận nhịp tim 10 giây")
    void connectWithValidToken() throws Exception {
        var acc = newVerifiedAccount();
        RawStomp ws = wsOpen();

        var reply = ws.connect(acc.accessToken());

        assertThat(reply.command()).isEqualTo("CONNECTED");
        assertThat(reply.header("version")).isEqualTo("1.2");
        assertThat(reply.header("heart-beat")).isEqualTo("10000,10000");
        assertThat(wsRegistry.countOf(userId(acc.email()))).isEqualTo(1);
    }

    @Test
    @DisplayName("Ping/pong: gửi /app/ping, nhận /user/queue/pong có đúng userId (lấy từ token) và echo")
    void pingPong() throws Exception {
        var acc = newVerifiedAccount();
        RawStomp ws = wsConnect(acc.accessToken());
        ws.subscribe("sub-0", "/user/queue/pong");

        ws.sendTo("/app/ping", "{\"echo\":\"xin chào\"}");

        var pong = ws.awaitFrame("MESSAGE", WAIT);
        assertThat(pong).as("phải nhận được pong").isNotNull();
        assertThat(pong.header("destination")).isEqualTo("/user/queue/pong");
        assertThat(pong.header("subscription")).isEqualTo("sub-0");
        assertThat(JsonPath.<Number>read(pong.body(), "$.userId").longValue()).isEqualTo(userId(acc.email()));
        assertThat(JsonPath.<String>read(pong.body(), "$.echo")).isEqualTo("xin chào");
        assertThat(JsonPath.<String>read(pong.body(), "$.serverTime")).isNotBlank();
    }

    @Test
    @DisplayName("Ping không kèm nội dung vẫn được: echo là null")
    void pingWithoutBody() throws Exception {
        var acc = newVerifiedAccount();
        RawStomp ws = wsConnect(acc.accessToken());
        ws.subscribe("sub-0", "/user/queue/pong");

        ws.send("SEND", Map.of("destination", "/app/ping"), null);

        var pong = ws.awaitFrame("MESSAGE", WAIT);
        assertThat(pong).isNotNull();
        assertThat(JsonPath.<Object>read(pong.body(), "$.echo")).isNull();
    }

    // ------------------------------------------------------------------ kết nối bị từ chối

    @Test
    @DisplayName("CONNECT không có token: ERROR UNAUTHORIZED và đóng kết nối")
    void noToken() throws Exception {
        RawStomp ws = wsOpen();

        assertRejected(ws.connect(null), ws, "UNAUTHORIZED");
    }

    static Stream<Arguments> badTokens() {
        return Stream.of(
                Arguments.of("chuỗi rác", "abc"),
                Arguments.of("giống JWT nhưng sai", "a.b.c"),
                Arguments.of("rỗng", ""),
                Arguments.of("sai kiểu Authorization (Basic)", "Basic dXNlcjpwYXNz"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("badTokens")
    @DisplayName("Token sai: ERROR UNAUTHORIZED và đóng kết nối")
    void garbageToken(String name, String token) throws Exception {
        RawStomp ws = wsOpen();

        assertRejected(ws.connect(token), ws, "UNAUTHORIZED");
    }

    @Test
    @DisplayName("Giả mạo: sửa chữ ký, ký bằng khóa lạ, hết hạn, không chữ ký (alg=none): đều UNAUTHORIZED")
    void forgedTokens() throws Exception {
        var acc = newVerifiedAccount();
        long id = userId(acc.email());
        String t = acc.accessToken();
        // Sửa một ký tự Ở GIỮA chữ ký. KHÔNG sửa ký tự cuối: chữ ký HS256 dài 43 ký tự base64url, ký tự cuối chỉ có 4 bit có nghĩa
        // (2 bit đệm bị bỏ qua khi giải mã), nên đổi nó đôi khi vẫn ra đúng chữ ký cũ và token vẫn hợp lệ (test chập chờn khoảng 1/16 số lần).
        int pos = t.lastIndexOf('.') + 5;
        String tampered = t.substring(0, pos) + (t.charAt(pos) == 'A' ? 'B' : 'A') + t.substring(pos + 1);
        Instant future = Instant.now().plusSeconds(600);

        String[] forged = {
                tampered,
                TokenForge.forge(id, "khoa-khac-hoan-toan-khoa-khac-hoan-toan-0123456789", future),
                TokenForge.forge(id, secret, Instant.now().minusSeconds(60)),
                TokenForge.forge(id, null, future)};
        for (String token : forged) {
            RawStomp ws = wsOpen();
            assertRejected(ws.connect(token), ws, "UNAUTHORIZED");
        }
        // Token dựng đúng khóa và còn hạn thì phải qua: chứng minh bộ dựng token trong test không sai
        RawStomp good = wsOpen();
        assertThat(good.connect(TokenForge.forge(id, secret, future)).command()).isEqualTo("CONNECTED");
    }

    @Test
    @DisplayName("Token đã bị thu hồi (đã đăng xuất): không kết nối được")
    void revokedTokenCannotConnect() throws Exception {
        var dev = login(newVerifiedAccount(), "Phone");
        api.post("/api/auth/logout", null, dev.accessToken());
        RawStomp ws = wsOpen();

        assertRejected(ws.connect(dev.accessToken()), ws, "UNAUTHORIZED");
    }

    @Test
    @DisplayName("Gửi khung khi CHƯA CONNECT: ERROR rồi đóng kết nối, và không có gì được ghi nhận là đã xác thực")
    void frameBeforeConnect() throws Exception {
        RawStomp ws = wsOpen();

        ws.subscribe("sub-0", "/user/queue/pong");
        ws.sendTo("/app/ping", "{}");

        // Spring tự chặn khung không có phiên (thông báo "Unknown session"), khung không tới bộ gác cổng của ta.
        // Bộ gác cổng vẫn có nhánh NOT_CONNECTED làm lớp phòng thủ thứ hai.
        var reply = ws.nextFrame(WAIT);
        assertThat(reply).isNotNull();
        assertThat(reply.command()).isEqualTo("ERROR");
        assertThat(ws.awaitClose(WAIT)).as("kết nối phải bị đóng").isNotNull();
        assertThat(wsRegistry.size()).isZero();
    }

    @Test
    @DisplayName("Phản hồi lỗi không lộ chi tiết nội bộ (không stack trace, tên lớp)")
    void errorFrameLeaksNothing() throws Exception {
        RawStomp ws = wsOpen();

        var reply = ws.connect("abc");

        assertThat(reply.command()).isEqualTo("ERROR");
        String everything = reply.headers() + reply.body();
        assertThat(everything).doesNotContain("Exception", "at com.", "org.springframework", "java.lang");
    }

    // ------------------------------------------------------------------ phân quyền kênh

    static Stream<Arguments> forbiddenSubscriptions() {
        return Stream.of(
                Arguments.of("/topic/room.15"),
                Arguments.of("/topic/*"),
                Arguments.of("/queue/pong"),                        // thiếu /user nên nghe được của MỌI người
                Arguments.of("/user/queue/*"),
                Arguments.of("/user/42/queue/pong"),                // đòi nghe kênh của người khác
                Arguments.of("/user/queue/a/b"),
                Arguments.of("/app/ping"));
    }

    @ParameterizedTest(name = "đăng ký {0}")
    @MethodSource("forbiddenSubscriptions")
    @DisplayName("Đăng ký kênh không được phép: ERROR FORBIDDEN_DESTINATION")
    void forbiddenSubscribe(String destination) throws Exception {
        RawStomp ws = wsConnect(newVerifiedAccount().accessToken());

        ws.subscribe("sub-x", destination);

        assertRejected(ws.nextFrame(WAIT), ws, "FORBIDDEN_DESTINATION");
    }

    @ParameterizedTest(name = "gửi tới {0}")
    @MethodSource("forbiddenSends")
    @DisplayName("Gửi thẳng tới kênh phát tin (không phải /app/...): ERROR FORBIDDEN_DESTINATION, không ai nhận được")
    void forbiddenSend(String destination) throws Exception {
        var victim = newVerifiedAccount();
        RawStomp listener = wsConnect(victim.accessToken());
        listener.subscribe("sub-0", "/user/queue/pong");
        RawStomp attacker = wsConnect(newVerifiedAccount().accessToken());

        attacker.sendTo(destination, "{\"giaMao\":\"tin của server\"}");

        assertRejected(attacker.nextFrame(WAIT), attacker, "FORBIDDEN_DESTINATION");
        assertThat(listener.nextFrame(QUIET)).as("người nghe không được nhận tin giả").isNull();
    }

    static Stream<Arguments> forbiddenSends() {
        return Stream.of(Arguments.of("/queue/pong"), Arguments.of("/topic/room.15"), Arguments.of("/user/queue/pong"),
                Arguments.of("/ping"));
    }

    // ------------------------------------------------------------------ cách ly giữa người dùng

    @Test
    @DisplayName("Hai người cùng đăng ký /user/queue/pong: A ping chỉ A nhận, B không nhận gì")
    void usersAreIsolated() throws Exception {
        RawStomp a = wsConnect(newVerifiedAccount().accessToken());
        RawStomp b = wsConnect(newVerifiedAccount().accessToken());
        a.subscribe("sub-a", "/user/queue/pong");
        b.subscribe("sub-b", "/user/queue/pong");

        a.sendTo("/app/ping", "{\"echo\":\"của A\"}");

        assertThat(a.awaitFrame("MESSAGE", WAIT)).isNotNull();
        assertThat(b.nextFrame(QUIET)).as("B không được nhận pong của A").isNull();
    }

    @Test
    @DisplayName("Server đẩy tin riêng cho một người: mọi thiết bị của người đó nhận, người khác không nhận")
    void serverPushReachesAllDevicesOfOneUser() throws Exception {
        var alice = newVerifiedAccount();
        RawStomp phone = wsConnect(alice.accessToken());
        RawStomp laptop = wsConnect(login(alice, "Laptop").accessToken());
        RawStomp bob = wsConnect(newVerifiedAccount().accessToken());
        for (RawStomp s : new RawStomp[] {phone, laptop, bob}) {
            s.subscribe("sub-0", "/user/queue/notice");
        }
        // Kênh đăng ký xong mới đẩy: chờ một nhịp cho server ghi nhận đăng ký
        Thread.sleep(300);

        messaging.convertAndSendToUser(String.valueOf(userId(alice.email())), "/queue/notice", Map.of("text", "xin chào"));

        assertThat(phone.awaitFrame("MESSAGE", WAIT)).as("điện thoại").isNotNull();
        assertThat(laptop.awaitFrame("MESSAGE", WAIT)).as("laptop").isNotNull();
        assertThat(bob.nextFrame(QUIET)).as("người khác không nhận").isNull();
    }

    // ------------------------------------------------------------------ lỗi khi xử lý một tin

    @Test
    @DisplayName("Tin có nội dung hỏng: báo lỗi ở /user/queue/errors, KẾT NỐI VẪN GIỮ và ping sau đó vẫn chạy")
    void badPayloadKeepsConnection() throws Exception {
        RawStomp ws = wsConnect(newVerifiedAccount().accessToken());
        ws.subscribe("sub-e", "/user/queue/errors");
        ws.subscribe("sub-p", "/user/queue/pong");

        ws.sendTo("/app/ping", "{khong phai json");

        var error = ws.awaitFrame("MESSAGE", WAIT);
        assertThat(error).isNotNull();
        assertThat(error.header("destination")).isEqualTo("/user/queue/errors");
        assertThat(JsonPath.<String>read(error.body(), "$.code")).isEqualTo("BAD_MESSAGE");
        assertThat(error.body()).doesNotContain("Exception", "at com.");
        assertThat(ws.isOpen()).isTrue();

        ws.sendTo("/app/ping", "{\"echo\":\"vẫn sống\"}");
        assertThat(ws.awaitFrame("MESSAGE", WAIT).body()).contains("vẫn sống");
    }

    @Test
    @DisplayName("echo quá dài: lỗi VALIDATION_ERROR ở /user/queue/errors")
    void echoTooLong() throws Exception {
        RawStomp ws = wsConnect(newVerifiedAccount().accessToken());
        ws.subscribe("sub-e", "/user/queue/errors");

        ws.sendTo("/app/ping", "{\"echo\":\"" + "x".repeat(201) + "\"}");

        var error = ws.awaitFrame("MESSAGE", WAIT);
        assertThat(error).isNotNull();
        assertThat(JsonPath.<String>read(error.body(), "$.code")).isEqualTo("VALIDATION_ERROR");
    }
}

package com.pairup.reference;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.pairup.reference.PairUpStompClient.AuthLostException;
import com.pairup.support.ChatTestBase;
import com.pairup.support.DmSocket;
import com.pairup.support.Json;
import com.pairup.support.TokenForge;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.OkHttpClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;

/**
 * Kiểm chứng PairUpStompClient (bản mẫu cho app Android) chạy với server THẬT: nối, đăng ký, nhận tin, tự nối lại, đăng ký lại,
 * làm mới token khi bị từ chối, bỏ cuộc đúng lúc, nhịp tim. Nếu test này đỏ thì đoạn mã mẫu trong docs/android-guide.md không còn đúng.
 */
class PairUpStompClientTest extends ChatTestBase {

    @Value("${pairup.jwt.secret}") String secret;

    private final List<PairUpStompClient> clients = new ArrayList<>();
    private final OkHttpClient http = new OkHttpClient();

    @AfterEach
    void stopClients() {
        clients.forEach(PairUpStompClient::stop);
    }

    /** Ghi lại mọi sự kiện của client theo thứ tự để test chờ và kiểm tra. */
    private static final class Log implements PairUpStompClient.Listener {
        final BlockingQueue<String> events = new LinkedBlockingQueue<>();
        final List<String> all = new ArrayList<>();

        private void add(String e) {
            synchronized (all) {
                all.add(e);
            }
            events.add(e);
        }

        @Override
        public void onConnected() {
            add("connected");
        }

        @Override
        public void onMessage(String destination, String body) {
            add("msg:" + destination + "|" + body);
        }

        @Override
        public void onServerError(String code) {
            add("error:" + code);
        }

        @Override
        public void onDisconnected(int closeCode, String reason, boolean willReconnect) {
            add("closed:" + closeCode + ":" + (reason == null ? "" : reason) + ":" + willReconnect);
        }

        @Override
        public void onAuthLost() {
            add("authlost");
        }

        /** Chờ sự kiện thỏa điều kiện (bỏ qua các sự kiện không khớp); trả sự kiện, null nếu quá hạn. */
        String await(java.util.function.Predicate<String> p, Duration timeout) throws InterruptedException {
            long deadline = System.nanoTime() + timeout.toNanos();
            while (true) {
                long left = deadline - System.nanoTime();
                if (left <= 0) {
                    return null;
                }
                String e = events.poll(left, TimeUnit.NANOSECONDS);
                if (e == null) {
                    return null;
                }
                if (p.test(e)) {
                    return e;
                }
            }
        }

        String awaitEvent(String prefix, Duration timeout) throws InterruptedException {
            return await(e -> e.startsWith(prefix), timeout);
        }

        int count(String prefix) {
            synchronized (all) {
                return (int) all.stream().filter(e -> e.startsWith(prefix)).count();
            }
        }
    }

    private PairUpStompClient newClient(PairUpStompClient.TokenProvider tokens, Log log, long initialBackoffMs) {
        PairUpStompClient c = new PairUpStompClient("ws://127.0.0.1:" + port() + "/ws", http, tokens, log, initialBackoffMs, 1_000);
        clients.add(c);
        return c;
    }

    private static PairUpStompClient.TokenProvider fixed(String token) {
        return forceRefresh -> token;
    }

    // ------------------------------------------------------------------ nối và nhận tin

    @Test
    @DisplayName("Nối, đăng ký kênh TRƯỚC khi nối xong vẫn được nhớ; gửi ping nhận pong; send() trả false khi chưa nối")
    void connectsSubscribesAndExchangesMessages() throws Exception {
        var acc = newVerifiedAccount();
        Log log = new Log();
        PairUpStompClient client = newClient(fixed(acc.accessToken()), log, 100);

        client.subscribe("pong", "/user/queue/pong");
        client.start();
        assertThat(client.send("/app/ping", "{}")).as("chưa nối thì không gửi được").isFalse();

        assertThat(log.awaitEvent("connected", Duration.ofSeconds(5))).isNotNull();
        awaitSubscribed(userId(acc.email()), "/user/queue/pong", 1);
        assertThat(client.isConnected()).isTrue();
        assertThat(client.send("/app/ping", Json.of("echo", "xin chào"))).isTrue();

        String msg = log.awaitEvent("msg:", Duration.ofSeconds(5));
        assertThat(msg).startsWith("msg:/user/queue/pong|");
        assertThat(JsonPath.<String>read(msg.substring(msg.indexOf('|') + 1), "$.echo")).isEqualTo("xin chào");
    }

    @Test
    @DisplayName("Chat từ đầu đến cuối: tin của người kia đến listener; tin gửi bằng client đến người kia")
    void directMessagesEndToEnd() throws Exception {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long conv = openConv(a, b);
        Log log = new Log();
        PairUpStompClient client = newClient(fixed(a.accessToken()), log, 100);
        client.subscribe("dm", "/user/queue/dm");
        client.start();
        log.awaitEvent("connected", Duration.ofSeconds(5));
        awaitSubscribed(userId(a.email()), "/user/queue/dm", 1);
        DmSocket sockB = dmSocket(b);

        sockB.send(conv, "b-1", "Hello A");
        String received = log.awaitEvent("msg:/user/queue/dm", Duration.ofSeconds(5));
        assertThat(received).isNotNull();
        String body = received.substring(received.indexOf('|') + 1);
        assertThat(JsonPath.<String>read(body, "$.type")).isEqualTo("MESSAGE");
        assertThat(JsonPath.<String>read(body, "$.message.content")).isEqualTo("Hello A");

        assertThat(client.send("/app/dm/send", Json.of("conversationId", conv, "clientMsgId", "a-1", "content", "Hi B"))).isTrue();
        String ack = log.awaitEvent("msg:/user/queue/dm", Duration.ofSeconds(5));
        assertThat(JsonPath.<String>read(ack.substring(ack.indexOf('|') + 1), "$.type")).isEqualTo("ACK");
        assertThat(JsonPath.<String>read(sockB.awaitEvent("MESSAGE", WAIT), "$.message.content")).isEqualTo("Hi B");
    }

    // ------------------------------------------------------------------ tự nối lại

    @Test
    @DisplayName("Server đóng vì đủ 24 giờ (4408): client tự nối lại, đăng ký LẠI kênh, ping lại vẫn nhận pong")
    void reconnectsAndResubscribesAfterServerClose() throws Exception {
        var acc = newVerifiedAccount();
        long id = userId(acc.email());
        Log log = new Log();
        PairUpStompClient client = newClient(fixed(acc.accessToken()), log, 100);
        client.subscribe("pong", "/user/queue/pong");
        client.start();
        log.awaitEvent("connected", Duration.ofSeconds(5));
        awaitSubscribed(id, "/user/queue/pong", 1);

        wsRegistry.closeExpired(Instant.now().plus(Duration.ofHours(25)));

        assertThat(log.awaitEvent("closed:4408:MAX_AGE:true", Duration.ofSeconds(5))).as("báo bị đóng và sẽ nối lại").isNotNull();
        assertThat(log.awaitEvent("connected", Duration.ofSeconds(5))).as("tự nối lại").isNotNull();
        awaitSubscribed(id, "/user/queue/pong", 1);
        client.send("/app/ping", Json.of("echo", "sau khi nối lại"));
        String msg = log.awaitEvent("msg:", Duration.ofSeconds(5));
        assertThat(msg).as("kênh được đăng ký lại").contains("sau khi nối lại");
    }

    @Test
    @DisplayName("Lỗi tạm thời khi xin token (mất mạng): thử lại có chờ, rồi nối được")
    void retriesAfterTransientTokenFailure() throws Exception {
        var acc = newVerifiedAccount();
        AtomicInteger calls = new AtomicInteger();
        Log log = new Log();
        PairUpStompClient client = newClient(forceRefresh -> {
            if (calls.incrementAndGet() <= 2) {
                throw new IOException("mất mạng");
            }
            return acc.accessToken();
        }, log, 100);

        client.start();

        assertThat(log.awaitEvent("connected", Duration.ofSeconds(10))).isNotNull();
        assertThat(calls.get()).isEqualTo(3);
        assertThat(log.count("authlost")).isZero();
    }

    @Test
    @DisplayName("reconnectNow(): khi hệ điều hành báo có mạng, nối NGAY thay vì chờ hết thời gian đếm")
    void reconnectNowSkipsTheWait() throws Exception {
        var acc = newVerifiedAccount();
        AtomicInteger calls = new AtomicInteger();
        Log log = new Log();
        PairUpStompClient client = new PairUpStompClient("ws://127.0.0.1:" + port() + "/ws", http, forceRefresh -> {
            if (calls.incrementAndGet() == 1) {
                throw new IOException("chưa có mạng");
            }
            return acc.accessToken();
        }, log, 60_000, 60_000);                       // chờ 1 phút nếu không có reconnectNow
        clients.add(client);

        client.start();
        Thread.sleep(500);
        assertThat(client.isConnected()).isFalse();
        client.reconnectNow();

        assertThat(log.awaitEvent("connected", Duration.ofSeconds(5))).isNotNull();
    }

    // ------------------------------------------------------------------ token bị từ chối

    @Test
    @DisplayName("Token hết hạn lúc nối: bị ERROR UNAUTHORIZED, client xin token MỚI (forceRefresh = true) rồi nối được")
    void expiredTokenIsRefreshedThenConnects() throws Exception {
        var acc = newVerifiedAccount();
        String expired = TokenForge.forge(userId(acc.email()), secret, Instant.now().minusSeconds(60));
        List<Boolean> forceFlags = new ArrayList<>();
        Log log = new Log();
        PairUpStompClient client = newClient(forceRefresh -> {
            forceFlags.add(forceRefresh);
            return forceRefresh ? acc.accessToken() : expired;
        }, log, 100);

        client.start();

        assertThat(log.awaitEvent("error:UNAUTHORIZED", Duration.ofSeconds(5))).isNotNull();
        assertThat(log.awaitEvent("connected", Duration.ofSeconds(10))).isNotNull();
        assertThat(forceFlags).containsExactly(false, true);
        assertThat(log.count("authlost")).isZero();
    }

    @Test
    @DisplayName("Phiên đã bị thu hồi và không làm mới được: client BỎ CUỘC đúng lúc (onAuthLost), không nối lại mãi")
    void givesUpWhenRefreshImpossible() throws Exception {
        var dev = login(newVerifiedAccount(), "Phone");
        api.post("/api/auth/logout", null, dev.accessToken());                  // token này đã bị thu hồi
        Log log = new Log();
        PairUpStompClient client = newClient(forceRefresh -> {
            if (forceRefresh) {
                throw new AuthLostException("refresh token đã bị thu hồi");
            }
            return dev.accessToken();
        }, log, 100);

        client.start();

        assertThat(log.awaitEvent("authlost", Duration.ofSeconds(10))).isNotNull();
        Thread.sleep(700);
        assertThat(client.isConnected()).isFalse();
        assertThat(log.count("connected")).isZero();
        assertThat(wsRegistry.size()).isZero();
    }

    @Test
    @DisplayName("TokenProvider vụng về luôn trả token bị thu hồi: sau 2 lần bị từ chối client bỏ cuộc, không lặp vô hạn")
    void givesUpAfterTwoRejections() throws Exception {
        var dev = login(newVerifiedAccount(), "Phone");
        api.post("/api/auth/logout", null, dev.accessToken());
        Log log = new Log();
        PairUpStompClient client = newClient(forceRefresh -> dev.accessToken(), log, 100);

        client.start();

        assertThat(log.awaitEvent("authlost", Duration.ofSeconds(10))).isNotNull();
        assertThat(log.count("error:UNAUTHORIZED")).isEqualTo(2);
    }

    @Test
    @DisplayName("Server đóng vì phiên bị thu hồi (4401) trong lúc đang nối: client xin token mới và nối lại được")
    void revokedWhileConnectedThenReconnectsWithNewToken() throws Exception {
        var acc = newVerifiedAccount();
        var phone = login(acc, "Phone");
        // Token thứ hai (cùng người) dùng để nối lại sau khi bị đóng
        var tablet = login(acc, "Tablet");
        List<Boolean> forceFlags = new ArrayList<>();
        Log log = new Log();
        PairUpStompClient client = newClient(forceRefresh -> {
            forceFlags.add(forceRefresh);
            return forceRefresh ? tablet.accessToken() : phone.accessToken();
        }, log, 100);
        client.start();
        log.awaitEvent("connected", Duration.ofSeconds(5));

        api.post("/api/auth/logout", null, phone.accessToken());                 // thu hồi đúng thiết bị phone

        assertThat(log.awaitEvent("closed:4401:REVOKED:true", Duration.ofSeconds(5))).isNotNull();
        assertThat(log.awaitEvent("connected", Duration.ofSeconds(10))).isNotNull();
        assertThat(forceFlags).containsExactly(false, true);
    }

    // ------------------------------------------------------------------ dừng, lỗi, nhịp tim

    @Test
    @DisplayName("stop(): đóng kết nối, sổ server sạch, và KHÔNG tự nối lại")
    void stopDoesNotReconnect() throws Exception {
        var acc = newVerifiedAccount();
        Log log = new Log();
        PairUpStompClient client = newClient(fixed(acc.accessToken()), log, 100);
        client.start();
        log.awaitEvent("connected", Duration.ofSeconds(5));

        client.stop();

        org.awaitility.Awaitility.await().atMost(WAIT).until(() -> wsRegistry.size() == 0);
        Thread.sleep(800);
        assertThat(wsRegistry.size()).as("không nối lại sau khi dừng").isZero();
        assertThat(log.count("connected")).isEqualTo(1);
        assertThat(client.send("/app/ping", "{}")).isFalse();
    }

    @Test
    @DisplayName("Đăng ký kênh bị cấm: nhận onServerError(FORBIDDEN_DESTINATION) rồi DỪNG, không nối lại liên tục")
    void forbiddenSubscriptionStopsTheClient() throws Exception {
        var acc = newVerifiedAccount();
        Log log = new Log();
        PairUpStompClient client = newClient(fixed(acc.accessToken()), log, 100);
        client.subscribe("bad", "/topic/room.15");
        client.start();

        assertThat(log.awaitEvent("error:FORBIDDEN_DESTINATION", Duration.ofSeconds(5))).isNotNull();
        assertThat(log.awaitEvent("closed:", Duration.ofSeconds(5))).endsWith(":false");
        Thread.sleep(800);
        assertThat(log.count("connected")).as("không nối lại").isEqualTo(1);
    }

    @Test
    @DisplayName("Nhịp tim: kết nối rảnh 45 giây vẫn sống (server đóng kết nối im lặng sau khoảng 30 đến 40 giây; client gửi nhịp tim mỗi 10 giây nên không bị đóng, watchdog không hủy nhầm)")
    void idleConnectionSurvivesThanksToHeartbeat() throws Exception {
        var acc = newVerifiedAccount();
        Log log = new Log();
        PairUpStompClient client = newClient(fixed(acc.accessToken()), log, 100);
        client.start();
        log.awaitEvent("connected", Duration.ofSeconds(5));

        Thread.sleep(45_000);                          // quá ngưỡng 3 chu kỳ (30 giây) cộng chu kỳ kiểm tra của server

        assertThat(client.isConnected()).isTrue();
        assertThat(log.count("closed:")).as("không bị đóng").isZero();
        assertThat(wsRegistry.countOf(userId(acc.email()))).isEqualTo(1);
    }
}

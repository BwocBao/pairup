package com.pairup.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import com.pairup.support.IntegrationTest;
import com.pairup.support.RawStomp;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.socket.CloseStatus;
import org.testcontainers.containers.GenericContainer;

/** Các giới hạn bảo vệ server: số lần bắt tay, kích thước khung, kết nối im lặng, và Redis ngừng. */
class WebSocketLimitsTest extends IntegrationTest {

    private static final Duration WAIT = Duration.ofSeconds(5);

    @Autowired
    @Qualifier("redis")
    GenericContainer<?> redisContainer;

    @Test
    @DisplayName("Bắt tay tối đa 60 lần mỗi phút từ một IP; lần 61 bị từ chối (429), chưa tạo kết nối")
    void handshakeRateLimit() throws Exception {
        for (int i = 0; i < 60; i++) {
            wsOpen();
        }

        assertThatThrownBy(this::wsOpen).hasStackTraceContaining("429");
    }

    @Test
    @DisplayName("Giới hạn bắt tay hết hạn (xóa khóa Redis) thì bắt tay lại được")
    void handshakeLimitResets() throws Exception {
        for (int i = 0; i < 61; i++) {
            try {
                wsOpen();
            } catch (Exception expected) {
                // lần cuối bị từ chối
            }
        }
        assertThatThrownBy(this::wsOpen).hasStackTraceContaining("429");

        clearRateLimit("rl:ws-handshake:*");

        assertThat(wsOpen().isOpen()).isTrue();
    }

    @Test
    @DisplayName("Kết nối mở rồi im lặng, không gửi CONNECT: bị server đóng sau thời gian chờ (5 giây)")
    void silentConnectionIsClosed() throws Exception {
        RawStomp ws = wsOpen();

        CloseStatus status = ws.awaitClose(Duration.ofSeconds(15));

        assertThat(status).as("kết nối im lặng phải bị đóng").isNotNull();
        assertThat(status.getCode()).isEqualTo(4400);
        assertThat(ws.isOpen()).isFalse();
    }

    @Test
    @DisplayName("Nhịp tim: app khai 10 giây mà im lặng (như mất sóng không báo) thì server phát hiện và đóng kết nối, dọn sổ")
    void deadClientIsDetectedByHeartbeat() throws Exception {
        var acc = newVerifiedAccount();
        RawStomp ws = wsOpen();
        assertThat(ws.connect(acc.accessToken(), "10000,10000").command()).isEqualTo("CONNECTED");
        assertThat(wsRegistry.countOf(userId(acc.email()))).isEqualTo(1);

        // Từ đây app không gửi gì nữa, kể cả nhịp tim. Server coi là chết sau 3 chu kỳ im lặng (30 giây) cộng chu kỳ kiểm tra (10 giây).
        CloseStatus status = ws.awaitClose(Duration.ofSeconds(45));

        assertThat(status).as("kết nối chết phải bị đóng nhờ nhịp tim").isNotNull();
        await().atMost(WAIT).until(() -> wsRegistry.countOf(userId(acc.email())) == 0);
    }

    @Test
    @DisplayName("Khung vượt 64 KB: kết nối bị đóng (mã 1009 quá lớn)")
    void oversizedFrameClosesConnection() throws Exception {
        RawStomp ws = wsConnect(newVerifiedAccount().accessToken());

        ws.sendTo("/app/ping", "{\"echo\":\"" + "x".repeat(70 * 1024) + "\"}");

        CloseStatus status = ws.awaitClose(WAIT);
        assertThat(status).as("khung quá lớn phải bị đóng").isNotNull();
        assertThat(status.getCode()).isEqualTo(1009);
    }

    @Test
    @DisplayName("Khung 20 KB (vượt mức 8 KB mặc định của Tomcat) vẫn được nhận; lỗi nghiệp vụ báo ở kênh lỗi, kết nối giữ nguyên")
    void mediumFrameIsAccepted() throws Exception {
        RawStomp ws = wsConnect(newVerifiedAccount().accessToken());
        ws.subscribe("sub-e", "/user/queue/errors");

        ws.sendTo("/app/ping", "{\"echo\":\"" + "x".repeat(20 * 1024) + "\"}");

        var error = ws.awaitFrame("MESSAGE", WAIT);
        assertThat(error).as("khung 20 KB phải tới được code xử lý").isNotNull();
        assertThat(JsonPath.<String>read(error.body(), "$.code")).isEqualTo("VALIDATION_ERROR");
        assertThat(ws.isOpen()).isTrue();
    }

    @Test
    @DisplayName("Redis ngừng: không kết nối được (đóng cửa khi lỗi, không để lọt); Redis chạy lại thì tự phục hồi")
    void redisOutage() throws Exception {
        var acc = newVerifiedAccount();
        RawStomp alreadyOpen = wsConnect(acc.accessToken());

        redisContainer.getDockerClient().pauseContainerCmd(redisContainer.getContainerId()).exec();
        try {
            assertThatThrownBy(this::wsOpen).as("bắt tay khi Redis ngừng").isInstanceOf(Exception.class);
        } finally {
            redisContainer.getDockerClient().unpauseContainerCmd(redisContainer.getContainerId()).exec();
        }

        await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(500)).untilAsserted(() -> {
            RawStomp retry = wsOpen();
            assertThat(retry.connect(acc.accessToken()).command()).isEqualTo("CONNECTED");
        });
        assertThat(alreadyOpen.isOpen()).as("kết nối đã mở trước đó không bị ảnh hưởng").isTrue();
    }
}

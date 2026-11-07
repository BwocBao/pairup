package com.pairup.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.pairup.support.IntegrationTest;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.testcontainers.containers.GenericContainer;

/**
 * Hệ thống "đóng cửa khi lỗi" (fail-closed): khi Redis không trả lời, mọi yêu cầu cần kiểm tra thu hồi token hoặc giới
 * hạn tần suất phải trả 500 NHANH (không treo hàng chục giây, không bị biến thành 401), thà từ chối còn hơn để lọt
 * token đã bị thu hồi. Redis chạy lại thì app tự phục hồi, không cần khởi động lại.
 * Cách mô phỏng: tạm dừng (pause) container Redis bằng Docker, rồi chạy tiếp (unpause).
 */
class RedisOutageTest extends IntegrationTest {

    @Autowired
    @Qualifier("redis")
    GenericContainer<?> redisContainer;

    private void pauseRedis() {
        redisContainer.getDockerClient().pauseContainerCmd(redisContainer.getContainerId()).exec();
    }

    private void resumeRedis() {
        try {
            redisContainer.getDockerClient().unpauseContainerCmd(redisContainer.getContainerId()).exec();
        } catch (RuntimeException ignored) {
            // đã chạy lại rồi
        }
    }

    @Test
    @DisplayName("Redis ngưng: yêu cầu cần đăng nhập và đăng nhập/đăng ký đều 500 trong vài giây; Redis chạy lại thì tự phục hồi")
    void failsClosedThenRecovers() {
        var acc = newVerifiedAccount();
        assertThat(me(acc.accessToken()).status()).isEqualTo(200);

        pauseRedis();
        try {
            long start = System.nanoTime();
            var protectedCall = me(acc.accessToken());
            var login = loginRaw(acc.email(), acc.password(), "D");
            var register = register(newEmail(), PASSWORD);
            Duration took = Duration.ofNanos(System.nanoTime() - start);

            assertThat(protectedCall.status()).as("không được biến thành 401 hay 200").isEqualTo(500);
            assertThat(login.status()).isEqualTo(500);
            assertThat(register.status()).isEqualTo(500);
            // Cả ba cùng một định dạng lỗi {code, message, details}: lỗi ở controller (đăng nhập/đăng ký) đi qua
            // GlobalExceptionHandler, còn lỗi ở bộ lọc JWT (yêu cầu cần đăng nhập) do chính bộ lọc trả (trước đây là
            // JSON mặc định của Spring Boot, không có "code", app khó xử lý thống nhất).
            assertThat(protectedCall.<String>at("$.code")).isEqualTo("INTERNAL_ERROR");
            assertThat(protectedCall.<String>at("$.message")).isEqualTo("Lỗi hệ thống, vui lòng thử lại sau");
            assertThat(protectedCall.headers().firstValue("Content-Type").orElse("")).contains("application/json");
            assertThat(login.<String>at("$.code")).isEqualTo("INTERNAL_ERROR");
            assertThat(register.<String>at("$.code")).isEqualTo("INTERNAL_ERROR");
            for (var r : java.util.List.of(protectedCall, login, register)) {
                assertThat(r.body()).as("không lộ chi tiết lỗi: %s", r.body())
                        .doesNotContain("Exception", "redis", "Redis", "Lettuce", "at com.");
            }
            assertThat(took).as("3 yêu cầu, mỗi yêu cầu chờ tối đa ~2 giây").isLessThan(Duration.ofSeconds(25));
        } finally {
            resumeRedis();
        }

        await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(500))
                .untilAsserted(() -> assertThat(me(acc.accessToken()).status()).isEqualTo(200));
        assertThat(loginRaw(acc.email(), acc.password(), "D").status()).isEqualTo(200);
    }
}

package com.pairup.user;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.IntegrationTest;
import com.pairup.support.Json;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** GET / PUT /api/users/me/settings: cài đặt cá nhân, tự tạo bản mặc định ở lần xem đầu, sửa từng phần. */
class SettingsTest extends IntegrationTest {

    @Test
    @DisplayName("Lần đầu xem: tự tạo cài đặt mặc định")
    void defaults() {
        var acc = newVerifiedAccount();

        var r = api.get("/api/users/me/settings", acc.accessToken());

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<Double>at("$.aiSpeed")).isEqualTo(1.0);
        assertThat(r.<Boolean>at("$.reminderEnabled")).isFalse();
        assertThat(r.<Integer>at("$.reminderDays")).isEqualTo(127);
        assertThat(r.<Boolean>at("$.showOnline")).isTrue();
        assertThat(r.<Boolean>at("$.aiMemoryEnabled")).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from user_preference", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("Xem nhiều lần không tạo thêm dòng")
    void repeatedGetKeepsOneRow() {
        var acc = newVerifiedAccount();
        for (int i = 0; i < 3; i++) {
            assertThat(api.get("/api/users/me/settings", acc.accessToken()).status()).isEqualTo(200);
        }
        assertThat(jdbc.queryForObject("select count(*) from user_preference", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("Sửa từng phần, lưu thật; trường không gửi giữ nguyên")
    void partialUpdate() {
        var acc = newVerifiedAccount();

        var put = api.put("/api/users/me/settings", Json.of("aiSpeed", 0.75, "reminderEnabled", true,
                "reminderTime", "20:00", "reminderDays", 62, "aiMemoryEnabled", false), acc.accessToken());

        assertThat(put.status()).isEqualTo(200);
        assertThat(put.<Double>at("$.aiSpeed")).isEqualTo(0.75);
        assertThat(put.<String>at("$.reminderTime")).isEqualTo("20:00:00");
        assertThat(put.<Boolean>at("$.showOnline")).as("trường không gửi giữ nguyên").isTrue();

        var get = api.get("/api/users/me/settings", acc.accessToken());
        assertThat(get.<Boolean>at("$.aiMemoryEnabled")).isFalse();
        assertThat(get.<Integer>at("$.reminderDays")).isEqualTo(62);
        assertThat(get.<Boolean>at("$.reminderEnabled")).isTrue();
    }

    @Test
    @DisplayName("Giá trị ngoài phạm vi: 400 (tốc độ AI chỉ 0.75/1.00/1.25, số ngày 0 đến 127, giờ đúng định dạng)")
    void invalidValues() {
        var acc = newVerifiedAccount();
        String t = acc.accessToken();

        assertThat(api.put("/api/users/me/settings", Json.of("aiSpeed", 2), t).status()).isEqualTo(400);
        assertThat(api.put("/api/users/me/settings", Json.of("aiSpeed", 0.5), t).status()).isEqualTo(400);
        assertThat(api.put("/api/users/me/settings", Json.of("aiSpeed", 1.1), t).status()).isEqualTo(400);
        assertThat(api.put("/api/users/me/settings", Json.of("reminderDays", 200), t).status()).isEqualTo(400);
        assertThat(api.put("/api/users/me/settings", Json.of("reminderDays", -1), t).status()).isEqualTo(400);
        assertThat(api.put("/api/users/me/settings", Json.of("reminderTime", "25:99"), t).status()).isEqualTo(400);
        assertThat(api.put("/api/users/me/settings", Json.of("reminderTime", "abc"), t).status()).isEqualTo(400);
        for (double ok : new double[] {0.75, 1.0, 1.25}) {
            assertThat(api.put("/api/users/me/settings", Json.of("aiSpeed", ok), t).status())
                    .as("aiSpeed %s hợp lệ", ok).isEqualTo(200);
        }
    }

    @Test
    @DisplayName("Cài đặt của mỗi người độc lập")
    void settingsAreIsolated() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        api.put("/api/users/me/settings", Json.of("reminderEnabled", true, "showOnline", false), a.accessToken());

        var other = api.get("/api/users/me/settings", b.accessToken());

        assertThat(other.<Boolean>at("$.reminderEnabled")).isFalse();
        assertThat(other.<Boolean>at("$.showOnline")).isTrue();
    }

    /** Chạy {@code n} yêu cầu CÙNG LÚC (chờ nhau ở vạch xuất phát để thật sự đồng thời) và trả mã trạng thái của từng yêu cầu. */
    private java.util.List<Integer> runConcurrently(int n, java.util.function.Supplier<com.pairup.support.Api.Resp> call)
            throws Exception {
        var pool = java.util.concurrent.Executors.newFixedThreadPool(n);
        var start = new java.util.concurrent.CountDownLatch(1);
        try {
            var futures = new java.util.ArrayList<java.util.concurrent.Future<Integer>>();
            for (int i = 0; i < n; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return call.get().status();
                }));
            }
            start.countDown();
            var out = new java.util.ArrayList<Integer>();
            for (var f : futures) {
                out.add(f.get());
            }
            return out;
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("8 yêu cầu XEM cài đặt đầu tiên cùng lúc: tất cả 200, chỉ tạo đúng 1 dòng (không lỗi 500 do tranh chấp)")
    void concurrentFirstGetCreatesOneRow() throws Exception {
        var acc = newVerifiedAccount();

        var statuses = runConcurrently(8, () -> api.get("/api/users/me/settings", acc.accessToken()));

        assertThat(statuses).as("mã trạng thái: %s", statuses).containsOnly(200);
        assertThat(jdbc.queryForObject("select count(*) from user_preference", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("8 yêu cầu SỬA cài đặt đầu tiên cùng lúc: tất cả 200, đúng 1 dòng, giá trị được lưu")
    void concurrentFirstPutCreatesOneRow() throws Exception {
        var acc = newVerifiedAccount();

        var statuses = runConcurrently(8, () ->
                api.put("/api/users/me/settings", Json.of("showOnline", false), acc.accessToken()));

        assertThat(statuses).as("mã trạng thái: %s", statuses).containsOnly(200);
        assertThat(jdbc.queryForObject("select count(*) from user_preference", Integer.class)).isEqualTo(1);
        assertThat(api.get("/api/users/me/settings", acc.accessToken()).<Boolean>at("$.showOnline")).isFalse();
    }

    @Test
    @DisplayName("Xóa tài khoản thì cài đặt xóa theo (CASCADE)")
    void deletedWithUser() {
        var acc = newVerifiedAccount();
        api.get("/api/users/me/settings", acc.accessToken());
        assertThat(jdbc.queryForObject("select count(*) from user_preference", Integer.class)).isEqualTo(1);

        jdbc.update("delete from users where email = ?", acc.email());

        assertThat(jdbc.queryForObject("select count(*) from user_preference", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from refresh_token", Integer.class)).isZero();
    }
}

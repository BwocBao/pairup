package com.pairup.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.support.Api;
import com.pairup.support.IntegrationTest;
import com.pairup.support.Json;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * POST /api/auth/refresh: xoay vòng refresh token, ân hạn, phát hiện dùng lại (thu hồi cả họ), hết hạn, tài khoản
 * khóa, và nhiều yêu cầu cùng lúc. "Họ" (family) = một thiết bị.
 */
class RefreshTokenTest extends IntegrationTest {

    /** Giả lập "đã dùng cách đây một phút" (vượt ân hạn 10 giây) mà không phải ngủ chờ. */
    private void ageUsedAt(String rawToken) {
        jdbc.update("update refresh_token set used_at = now() - interval '1 minute' where token_hash = ?",
                sha256(rawToken));
    }

    private int revokedInFamily(UUID family) {
        return jdbc.queryForObject(
                "select count(*) from refresh_token where family_id = ? and revoked_at is not null", Integer.class, family);
    }

    private int totalInFamily(UUID family) {
        return jdbc.queryForObject("select count(*) from refresh_token where family_id = ?", Integer.class, family);
    }

    @Test
    @DisplayName("Làm mới: nhận access + refresh token MỚI cùng họ, token cũ được đánh dấu đã dùng và nối tới token mới")
    void rotation() {
        var dev = login(newVerifiedAccount(), "Phone");

        var r = refresh(dev.refreshToken());

        assertThat(r.status()).isEqualTo(200);
        String newRefresh = r.at("$.refreshToken");
        String newAccess = r.at("$.accessToken");
        assertThat(newRefresh).isNotEqualTo(dev.refreshToken()).hasSize(43);
        assertThat(r.<Integer>at("$.expiresIn")).isEqualTo(900);
        assertThat(jwtService.parse(newAccess).orElseThrow().familyId())
                .as("access token mới vẫn thuộc đúng thiết bị cũ").isEqualTo(dev.familyId(jwtService));
        assertThat(me(newAccess).status()).isEqualTo(200);

        var old = jdbc.queryForMap("select * from refresh_token where token_hash = ?", sha256(dev.refreshToken()));
        assertThat(old.get("used_at")).isNotNull();
        assertThat(old.get("replaced_by")).isNotNull();
        assertThat(old.get("revoked_at")).isNull();
        var next = jdbc.queryForMap("select * from refresh_token where token_hash = ?", sha256(newRefresh));
        assertThat(next.get("id")).isEqualTo(old.get("replaced_by"));
        assertThat(next.get("device_name")).as("tên thiết bị được giữ").isEqualTo("Phone");
    }

    @Test
    @DisplayName("Chuỗi nhiều lần làm mới liên tiếp, mỗi lần dùng token vừa nhận, đều thành công")
    void chainOfRotations() {
        String token = login(newVerifiedAccount(), "Phone").refreshToken();
        for (int i = 0; i < 5; i++) {
            var r = refresh(token);
            assertThat(r.status()).as("lần %d", i + 1).isEqualTo(200);
            token = r.at("$.refreshToken");
        }
    }

    @Test
    @DisplayName("Dùng lại token cũ NGAY (trong ân hạn): vẫn 200, vì app có thể gửi trùng do mạng chậm; mốc used_at giữ nguyên")
    void reuseWithinGraceIsAllowed() {
        var dev = login(newVerifiedAccount(), "Phone");
        assertThat(refresh(dev.refreshToken()).status()).isEqualTo(200);
        Timestamp firstUse = jdbc.queryForObject(
                "select used_at from refresh_token where token_hash = ?", Timestamp.class, sha256(dev.refreshToken()));

        var again = refresh(dev.refreshToken());

        assertThat(again.status()).isEqualTo(200);
        assertThat(again.<String>at("$.refreshToken")).isNotEqualTo(dev.refreshToken());
        Timestamp afterSecondUse = jdbc.queryForObject(
                "select used_at from refresh_token where token_hash = ?", Timestamp.class, sha256(dev.refreshToken()));
        assertThat(afterSecondUse).as("ân hạn không bị kéo dài mãi").isEqualTo(firstUse);
    }

    @Test
    @DisplayName("Dùng lại token cũ SAU ân hạn: 401 REFRESH_REUSED, cả họ bị thu hồi (cả token mới), access token chết ngay")
    void reuseAfterGraceRevokesFamily() {
        var dev = login(newVerifiedAccount(), "Phone");
        UUID family = dev.familyId(jwtService);
        var rotated = refresh(dev.refreshToken());
        String newRefresh = rotated.at("$.refreshToken");
        String newAccess = rotated.at("$.accessToken");
        assertThat(me(newAccess).status()).isEqualTo(200);

        ageUsedAt(dev.refreshToken());
        var reuse = refresh(dev.refreshToken());

        assertThat(reuse.status()).isEqualTo(401);
        assertThat(reuse.code()).isEqualTo("REFRESH_REUSED");
        assertThat(refresh(newRefresh).status()).as("token mới của cùng họ cũng bị thu hồi").isEqualTo(401);
        assertThat(me(newAccess).status()).as("access token cùng họ bị chặn NGAY (Redis)").isEqualTo(401);
        assertThat(me(dev.accessToken()).status()).isEqualTo(401);
        // Việc thu hồi phải được LƯU dù yêu cầu trả lỗi (noRollbackFor): nếu bị hoàn tác, dòng này sẽ bằng 0
        assertThat(revokedInFamily(family)).isEqualTo(totalInFamily(family)).isPositive();
    }

    @Test
    @DisplayName("Thu hồi cả họ không ảnh hưởng thiết bị khác của cùng người")
    void reuseDoesNotAffectOtherDevices() {
        var acc = newVerifiedAccount();
        var phone = login(acc, "Phone");
        var laptop = login(acc, "Laptop");
        refresh(phone.refreshToken());
        ageUsedAt(phone.refreshToken());
        assertThat(refresh(phone.refreshToken()).status()).isEqualTo(401);

        assertThat(me(laptop.accessToken()).status()).isEqualTo(200);
        assertThat(refresh(laptop.refreshToken()).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Token bịa, rỗng, thiếu, hoặc là access token: lỗi, không bao giờ 500")
    void invalidTokens() {
        var bogus = refresh("abc");
        assertThat(bogus.status()).isEqualTo(401);
        assertThat(bogus.code()).isEqualTo("INVALID_REFRESH");
        assertThat(refresh(UUID.randomUUID().toString()).status()).isEqualTo(401);
        assertThat(refresh(newVerifiedAccount().accessToken()).status()).isEqualTo(401);
        assertThat(api.post("/api/auth/refresh", Json.of("refreshToken", "")).status()).isEqualTo(400);
        assertThat(api.post("/api/auth/refresh", "{}").status()).isEqualTo(400);
        assertThat(api.post("/api/auth/refresh", "khong phai json").status()).isEqualTo(400);
    }

    @Test
    @DisplayName("Refresh token hết hạn (30 ngày): 401 INVALID_REFRESH")
    void expiredRefreshToken() {
        var dev = login(newVerifiedAccount(), "Phone");
        jdbc.update("update refresh_token set expires_at = now() - interval '1 second' where token_hash = ?",
                sha256(dev.refreshToken()));

        var r = refresh(dev.refreshToken());

        assertThat(r.status()).isEqualTo(401);
        assertThat(r.code()).isEqualTo("INVALID_REFRESH");
    }

    @Test
    @DisplayName("Tài khoản bị khóa: 403 ACCOUNT_BANNED, cả họ bị thu hồi (và việc thu hồi được lưu)")
    void bannedUserCannotRefresh() {
        var dev = login(newVerifiedAccount(), "Phone");
        UUID family = dev.familyId(jwtService);
        jdbc.update("update users set status = 'BANNED' where id = ?", userId(dev.email()));

        var r = refresh(dev.refreshToken());

        assertThat(r.status()).isEqualTo(403);
        assertThat(r.code()).isEqualTo("ACCOUNT_BANNED");
        assertThat(revokedInFamily(family)).isEqualTo(totalInFamily(family)).isPositive();
        assertThat(me(dev.accessToken()).status()).as("access token của họ bị chặn ngay").isEqualTo(401);
    }

    @Test
    @DisplayName("Hai người khác nhau có refresh token độc lập, token người này không làm mới được phiên người kia")
    void tokensAreIndependentPerUser() {
        var a = login(newVerifiedAccount(), "A");
        var b = login(newVerifiedAccount(), "B");
        var rb = refresh(b.refreshToken());
        assertThat(rb.<String>at("$.user.email")).isEqualTo(b.email());
        var ra = refresh(a.refreshToken());
        assertThat(ra.<String>at("$.user.email")).isEqualTo(a.email());
    }

    @Test
    @DisplayName("8 yêu cầu làm mới CÙNG LÚC bằng cùng một token: không lỗi 500, không bế tắc, mỗi lần nhận token khác nhau")
    void concurrentRefreshSameToken() throws Exception {
        var dev = login(newVerifiedAccount(), "Phone");
        UUID family = dev.familyId(jwtService);
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Callable<Api.Resp>> jobs = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                jobs.add(() -> refresh(dev.refreshToken()));
            }
            List<Api.Resp> results = new ArrayList<>();
            for (Future<Api.Resp> f : pool.invokeAll(jobs)) {
                results.add(f.get());
            }

            assertThat(results).extracting(Api.Resp::status).as("tất cả trong ân hạn nên đều 200").containsOnly(200);
            var tokens = new HashSet<String>();
            results.forEach(r -> tokens.add(r.at("$.refreshToken")));
            assertThat(tokens).as("mỗi yêu cầu nhận một token riêng").hasSize(threads);
            // 1 token gốc + 8 token mới, cùng một họ; token gốc chỉ có MỘT mốc used_at
            assertThat(totalInFamily(family)).isEqualTo(1 + threads);

            // Sau ân hạn, dùng lại token gốc phải thu hồi sạch cả họ: không token nào (kể cả 8 token mới) còn dùng được
            ageUsedAt(dev.refreshToken());
            assertThat(refresh(dev.refreshToken()).code()).isEqualTo("REFRESH_REUSED");
            for (String t : tokens) {
                assertThat(refresh(t).status()).isEqualTo(401);
            }
        } finally {
            pool.shutdownNow();
        }
    }
}

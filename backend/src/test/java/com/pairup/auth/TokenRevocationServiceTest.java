package com.pairup.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.common.security.AuthPrincipal;
import com.pairup.common.security.TokenRevocationService;
import com.pairup.support.IntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Kiểm tra trực tiếp danh sách đen access token với mốc thời gian CỐ ĐỊNH, để bắt các ca biên về mili giây mà test
 * qua HTTP không tái hiện chắc chắn được (ví dụ: đổi mật khẩu vừa thu hồi vừa cấp token mới trong cùng một mili giây).
 */
class TokenRevocationServiceTest extends IntegrationTest {

    @Autowired TokenRevocationService revocation;

    private AuthPrincipal principal(long userId, UUID family, long issuedAtMs) {
        return new AuthPrincipal(userId, "USER", family, UUID.randomUUID().toString(), issuedAtMs,
                Instant.now().plus(Duration.ofMinutes(15)));
    }

    @Test
    @DisplayName("Mốc 'thu hồi trước thời điểm T': token cấp TRƯỚC T bị chặn; cấp ĐÚNG T hoặc sau T thì KHÔNG (chống chặn nhầm token mới)")
    void revokedBeforeBoundary() {
        long user = 42;
        long mark = 1_700_000_000_000L;
        redis.opsForValue().set("auth:revoked-before:" + user, String.valueOf(mark));

        assertThat(revocation.isRevoked(principal(user, UUID.randomUUID(), mark - 1))).as("cấp trước mốc").isTrue();
        assertThat(revocation.isRevoked(principal(user, UUID.randomUUID(), mark))).as("cấp đúng mili giây của mốc").isFalse();
        assertThat(revocation.isRevoked(principal(user, UUID.randomUUID(), mark + 1))).as("cấp sau mốc").isFalse();
    }

    @Test
    @DisplayName("Mốc thu hồi của người này không ảnh hưởng người khác")
    void revokedBeforeIsPerUser() {
        redis.opsForValue().set("auth:revoked-before:1", String.valueOf(2_000_000_000_000L));

        assertThat(revocation.isRevoked(principal(1, UUID.randomUUID(), 1_000))).isTrue();
        assertThat(revocation.isRevoked(principal(2, UUID.randomUUID(), 1_000))).isFalse();
    }

    @Test
    @DisplayName("Họ bị đưa vào danh sách đen: chặn mọi token của họ đó, không chặn họ khác")
    void familyDenyList() {
        UUID bad = UUID.randomUUID();
        UUID good = UUID.randomUUID();
        revocation.revokeFamily(bad);

        assertThat(revocation.isRevoked(principal(1, bad, System.currentTimeMillis()))).isTrue();
        assertThat(revocation.isRevoked(principal(1, good, System.currentTimeMillis()))).isFalse();
    }

    @Test
    @DisplayName("Chưa thu hồi gì: không chặn")
    void nothingRevoked() {
        assertThat(revocation.isRevoked(principal(7, UUID.randomUUID(), System.currentTimeMillis()))).isFalse();
    }

    @Test
    @DisplayName("revokeUserTokensIssuedBefore ghi mốc ~ bây giờ: token cấp trước đó bị chặn, token cấp sau đó thì không")
    void revokeUserTokensIssuedBeforeNow() throws InterruptedException {
        long user = 9;
        long before = System.currentTimeMillis() - 5;
        revocation.revokeUserTokensIssuedBefore(user);
        Thread.sleep(5);
        long after = System.currentTimeMillis();

        assertThat(revocation.isRevoked(principal(user, UUID.randomUUID(), before))).isTrue();
        assertThat(revocation.isRevoked(principal(user, UUID.randomUUID(), after))).isFalse();
    }
}

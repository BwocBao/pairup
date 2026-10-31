package com.pairup.call;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pairup.call.service.AgoraRtcTokenProvider;
import com.pairup.call.service.RtcCredentials;
import com.pairup.support.AgoraTokens;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** Ký token Agora (không cần server, không cần Docker): các trạng thái cấu hình và nội dung token. */
class AgoraRtcTokenProviderTest {

    private static final String APP_ID = "0123456789abcdef0123456789abcdef";
    private static final String CERTIFICATE = "fedcba9876543210fedcba9876543210";

    private static AgoraRtcTokenProvider provider(String appId, String certificate) {
        AgoraRtcTokenProvider p = new AgoraRtcTokenProvider();
        ReflectionTestUtils.setField(p, "appId", appId);
        ReflectionTestUtils.setField(p, "appCertificate", certificate);
        ReflectionTestUtils.setField(p, "tokenTtl", Duration.ofHours(1));
        return p;
    }

    @Test
    @DisplayName("Chưa có App ID thì coi là chưa cấu hình (API gọi sẽ trả 503)")
    void notConfiguredWithoutAppId() {
        assertThat(provider("", CERTIFICATE).isConfigured()).isFalse();
        assertThat(provider(null, CERTIFICATE).isConfigured()).isFalse();
        assertThat(provider("  ", CERTIFICATE).isConfigured()).isFalse();
        assertThat(provider(APP_ID, CERTIFICATE).isConfigured()).isTrue();
    }

    @Test
    @DisplayName("Có App ID và App Certificate: ký token thật, giải ra đúng phòng, uid, quyền và hạn 1 giờ")
    void signsRealToken() throws Exception {
        RtcCredentials c = provider(APP_ID, CERTIFICATE).issue("room-1", 42);

        assertThat(c.appId()).isEqualTo(APP_ID);
        assertThat(c.channel()).isEqualTo("room-1");
        assertThat(c.uid()).isEqualTo(42);
        assertThat(c.expiresAt()).isBetween(Instant.now().plusSeconds(3590), Instant.now().plusSeconds(3610));
        AgoraTokens.assertSignedFor(c.token(), APP_ID, CERTIFICATE, "room-1", 42, 3600);
    }

    @Test
    @DisplayName("Khóa khác thì token khác, hai người cùng phòng có token khác nhau")
    void tokensDifferPerUser() {
        var p = provider(APP_ID, CERTIFICATE);
        AgoraTokens.assertSignedFor(p.issue("room-1", 1).token(), APP_ID, CERTIFICATE, "room-1", 1, 3600);
        // token của người này KHÔNG hợp lệ cho người kia, cho phòng khác, hoặc với chứng chỉ khác
        assertThatThrownBy(() -> AgoraTokens.assertSignedFor(p.issue("room-1", 1).token(), APP_ID, CERTIFICATE, "room-1", 2, 3600))
                .isInstanceOf(AssertionError.class);
        assertThatThrownBy(() -> AgoraTokens.assertSignedFor(p.issue("room-1", 1).token(), APP_ID, CERTIFICATE, "room-2", 1, 3600))
                .isInstanceOf(AssertionError.class);
        assertThatThrownBy(() -> AgoraTokens.assertSignedFor(p.issue("room-1", 1).token(), APP_ID, "00000000000000000000000000000000", "room-1", 1, 3600))
                .isInstanceOf(AssertionError.class);

        assertThat(p.issue("room-1", 1).token()).isNotEqualTo(p.issue("room-1", 2).token());
        assertThat(p.issue("room-1", 1).token()).isNotEqualTo(p.issue("room-2", 1).token());
    }

    @Test
    @DisplayName("Có App ID nhưng chưa có App Certificate: token rỗng (chỉ dùng với dự án Agora ở chế độ Testing)")
    void emptyTokenWithoutCertificate() {
        RtcCredentials c = provider(APP_ID, "").issue("room-1", 42);

        assertThat(c.token()).isEmpty();
        assertThat(c.appId()).isEqualTo(APP_ID);
        assertThat(c.uid()).isEqualTo(42);
    }

    @Test
    @DisplayName("Mã người dùng ngoài khoảng uid hợp lệ (<= 0 hoặc vượt int) bị từ chối thay vì ký sai")
    void rejectsInvalidUid() {
        var p = provider(APP_ID, CERTIFICATE);

        assertThatThrownBy(() -> p.issue("room-1", 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> p.issue("room-1", -5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> p.issue("room-1", (long) Integer.MAX_VALUE + 1)).isInstanceOf(IllegalArgumentException.class);
        assertThat(p.issue("room-1", Integer.MAX_VALUE).uid()).isEqualTo(Integer.MAX_VALUE);
    }
}

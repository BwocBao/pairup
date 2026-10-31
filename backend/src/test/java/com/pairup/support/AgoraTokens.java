package com.pairup.support;

import static org.assertj.core.api.Assertions.assertThat;

import io.agora.media.AccessToken2;

/**
 * Kiểm token vào phòng Agora trong test, bằng cách KÝ LẠI. Đọc App ID, hạn, giờ cấp và số ngẫu nhiên (salt) từ chính token, rồi dựng lại token mong đợi
 * từ App Certificate, tên phòng, uid và quyền gửi tiếng/hình/dữ liệu bằng thư viện chính thức của Agora. Hai chuỗi giống hệt nhau nghĩa là token đúng là
 * do chứng chỉ đó ký cho đúng phòng và đúng uid; sai một trong ba thì chuỗi khác hẳn (chữ ký đổi).
 *
 * Không đọc ngược dịch vụ RTC từ token vì hàm parse của thư viện 2.1.3 không điền tên phòng và uid khi đọc.
 */
public final class AgoraTokens {

    private AgoraTokens() {
    }

    /** Khẳng định {@code token} do {@code certificate} ký cho người dùng {@code uid} vào phòng {@code channel} (quyền gửi tiếng và hình), sống {@code ttlSeconds}. */
    public static void assertSignedFor(String token, String appId, String certificate, String channel, int uid, int ttlSeconds) {
        AccessToken2 parsed = new AccessToken2();
        assertThat(parsed.parse(token)).as("token giải được").isTrue();
        assertThat(parsed.appId).isEqualTo(appId);
        assertThat(parsed.expire).as("hạn token (giây)").isEqualTo(ttlSeconds);

        AccessToken2 expected = new AccessToken2(appId, certificate, parsed.expire);
        expected.issueTs = parsed.issueTs;
        expected.salt = parsed.salt;
        AccessToken2.ServiceRtc rtc = new AccessToken2.ServiceRtc(channel, String.valueOf(uid));
        rtc.addPrivilegeRtc(AccessToken2.PrivilegeRtc.PRIVILEGE_JOIN_CHANNEL, ttlSeconds);
        rtc.addPrivilegeRtc(AccessToken2.PrivilegeRtc.PRIVILEGE_PUBLISH_AUDIO_STREAM, ttlSeconds);
        rtc.addPrivilegeRtc(AccessToken2.PrivilegeRtc.PRIVILEGE_PUBLISH_VIDEO_STREAM, ttlSeconds);
        rtc.addPrivilegeRtc(AccessToken2.PrivilegeRtc.PRIVILEGE_PUBLISH_DATA_STREAM, ttlSeconds);
        expected.addService(rtc);
        try {
            assertThat(expected.build()).as("token ký đúng chứng chỉ, phòng %s, uid %d", channel, uid).isEqualTo(token);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}

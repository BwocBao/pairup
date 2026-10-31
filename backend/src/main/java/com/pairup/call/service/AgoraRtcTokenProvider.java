package com.pairup.call.service;

import io.agora.media.RtcTokenBuilder2;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Ký token vào phòng gọi của Agora bằng thư viện CHÍNH THỨC của Agora (io.agora:authentication, loại AccessToken2).
 *
 * Cách Agora kiểm tra: app Android đưa token cho SDK, SDK gửi lên máy chủ Agora, Agora kiểm chữ ký bằng App Certificate của dự án. Chữ ký
 * chứng minh "server PairUp cho phép uid này vào phòng này tới lúc này". App Certificate chỉ nằm trên server (biến môi trường
 * AGORA_APP_CERTIFICATE), không bao giờ xuống app. App ID thì công khai (app cần nó để khởi tạo SDK).
 *
 * uid trong phòng = mã người dùng trong CSDL, nên mỗi người luôn là một uid cố định và hai máy của cùng một người không đè lên nhau
 * (mỗi người chỉ có một cuộc gọi cùng lúc).
 *
 * Trạng thái cấu hình:
 *  - Chưa có App ID: isConfigured() = false, API bắt đầu cuộc gọi trả 503 CALL_NOT_CONFIGURED.
 *  - Có App ID, chưa có App Certificate: token rỗng. Chỉ vào được phòng nếu dự án Agora đặt chế độ "Testing mode: App ID" (ai biết App ID
 *    cũng vào được). Dùng để thử khi chưa bật chứng chỉ, KHÔNG dùng khi chạy thật.
 *  - Có cả hai: ký thật.
 */
@Component
public class AgoraRtcTokenProvider implements RtcTokenProvider {

    private static final Logger log = LoggerFactory.getLogger(AgoraRtcTokenProvider.class);

    private final RtcTokenBuilder2 builder = new RtcTokenBuilder2();

    @Value("${pairup.call.agora.app-id:}") private String appId;
    @Value("${pairup.call.agora.app-certificate:}") private String appCertificate;
    @Value("${pairup.call.token-ttl:PT1H}") private Duration tokenTtl;

    @Override
    public boolean isConfigured() {
        return appId != null && !appId.isBlank();
    }

    @Override
    public RtcCredentials issue(String channel, long userId) {
        if (userId <= 0 || userId > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Mã người dùng không dùng được làm uid của phòng gọi: " + userId);
        }
        int uid = (int) userId;
        int seconds = (int) tokenTtl.toSeconds();
        Instant expiresAt = Instant.now().plus(tokenTtl);
        if (appCertificate == null || appCertificate.isBlank()) {
            log.warn("Chưa đặt AGORA_APP_CERTIFICATE: cấp token RỖNG (chỉ chạy được với dự án Agora ở chế độ Testing, không an toàn)");
            return new RtcCredentials(appId, channel, uid, "", expiresAt);
        }
        // tokenExpire và privilegeExpire đều tính bằng giây KỂ TỪ LÚC KÝ: token hết hạn thì không vào phòng được nữa, còn quyền gửi tiếng/hình
        // đang dùng trong phòng cũng hết cùng lúc; app xin token mới (GET /api/calls/{id}) trước khi hết hạn.
        String token = builder.buildTokenWithUid(appId, appCertificate, channel, uid, RtcTokenBuilder2.Role.ROLE_PUBLISHER, seconds, seconds);
        return new RtcCredentials(appId, channel, uid, token, expiresAt);
    }
}

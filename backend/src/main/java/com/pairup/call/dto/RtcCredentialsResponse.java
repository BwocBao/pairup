package com.pairup.call.dto;

import com.pairup.call.service.RtcCredentials;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** Thông tin để app vào phòng gọi trên SDK Agora: đưa đúng các giá trị này cho {@code RtcEngine.joinChannel(token, channel, null, uid)}. */
public record RtcCredentialsResponse(
        @Schema(description = "App ID của dự án Agora, dùng để khởi tạo SDK (RtcEngine.create). Công khai, không phải bí mật.", example = "0123456789abcdef0123456789abcdef")
        String appId,
        @Schema(description = "Tên phòng gọi. Hai người cùng vào đúng phòng này.", example = "pu3f2a9c1e4b7d4e0f8a1b2c3d4e5f6a7b")
        String channel,
        @Schema(description = "Mã của BẠN trong phòng (uid), bằng mã người dùng của bạn. Truyền đúng số này khi vào phòng; token chỉ hợp lệ với uid này.", example = "7")
        int uid,
        @Schema(description = "Token vào phòng do server ký, sống khoảng 1 giờ. Chuỗi rỗng nghĩa là server chưa bật chứng chỉ Agora (chỉ gặp khi thử).",
                example = "007eJxTYBBvFfH4w...")
        String token,
        @Schema(description = "Lúc token hết hạn. Trước lúc này, gọi lại GET /api/calls/{callId} để lấy token mới.", example = "2026-11-01T10:30:00Z")
        Instant expiresAt) {

    public static RtcCredentialsResponse of(RtcCredentials c) {
        return c == null ? null : new RtcCredentialsResponse(c.appId(), c.channel(), c.uid(), c.token(), c.expiresAt());
    }
}

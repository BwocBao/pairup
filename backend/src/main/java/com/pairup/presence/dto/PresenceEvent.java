package com.pairup.presence.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Sự kiện WebSocket ở kênh `/user/queue/presence`: một người bạn vừa online hoặc offline. */
public record PresenceEvent(
        @Schema(description = "Luôn là `PRESENCE`.", example = "PRESENCE")
        String type,
        @Schema(description = "Mã người dùng của người bạn có thay đổi (so với `peer.id` trong danh sách cuộc trò chuyện).", example = "7")
        Long userId,
        @Schema(description = "`true` = vừa online (hiện chấm xanh), `false` = vừa offline.", example = "true")
        boolean online) {

    public static PresenceEvent of(Long userId, boolean online) {
        return new PresenceEvent("PRESENCE", userId, online);
    }
}

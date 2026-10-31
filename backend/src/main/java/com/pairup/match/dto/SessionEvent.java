package com.pairup.match.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/**
 * Sự kiện của một buổi đang diễn ra, đẩy xuống app ở kênh riêng /user/queue/session: người kia rớt mạng, quay lại, hoặc buổi đã kết thúc
 * (xem docs/websocket.md mục 13).
 */
public record SessionEvent(
        @Schema(description = "PEER_DISCONNECTED (người kia mất kết nối, đang chờ họ quay lại), PEER_RECONNECTED (họ đã quay lại), "
                + "PEER_MEDIA (người kia bật/tắt mic hoặc camera, xem `mic` và `camera`), SESSION_ENDED (buổi đã kết thúc: rời phòng gọi và hiện màn kết thúc).",
                allowableValues = {"PEER_DISCONNECTED", "PEER_RECONNECTED", "PEER_MEDIA", "SESSION_ENDED"}, example = "SESSION_ENDED")
        String type,
        @Schema(description = "Mã buổi luyện.", example = "3f2a9c1e-4b7d-4e0f-8a1b-2c3d4e5f6a7b")
        UUID sessionId,
        @Schema(description = "Chỉ có ở SESSION_ENDED. END (một bên bấm kết thúc), NEXT (một bên bấm Next), DISCONNECT (mất kết nối quá lâu).",
                nullable = true, allowableValues = {"END", "NEXT", "DISCONNECT"}, example = "END")
        String reason,
        @Schema(description = "Chỉ có ở SESSION_ENDED. true nếu NGƯỜI KIA là người kết thúc (hoặc bấm Next); false nếu chính bạn, hoặc do mất kết nối.", nullable = true, example = "true")
        Boolean byPeer,
        @Schema(description = "Chỉ có ở SESSION_ENDED. Thời lượng buổi, tính bằng giây.", nullable = true, example = "245")
        Integer durationSeconds,
        @Schema(description = "Chỉ có ở SESSION_ENDED. Mã cuộc trò chuyện của hai người (đã có từ lúc ghép, giống `session.conversationId`): dùng để \"Lưu bạn luyện\" (API kết bạn), nhắn tin, chặn.",
                nullable = true, example = "12")
        Long conversationId,
        @Schema(description = "Chỉ có ở PEER_MEDIA. Mic của NGƯỜI KIA: true bật, false tắt.", nullable = true, example = "false")
        Boolean mic,
        @Schema(description = "Chỉ có ở PEER_MEDIA. Camera của NGƯỜI KIA: true bật, false tắt.", nullable = true, example = "true")
        Boolean camera) {
}

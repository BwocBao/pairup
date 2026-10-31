package com.pairup.call.dto;

import com.pairup.chat.dto.PeerResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/**
 * Sự kiện cuộc gọi đẩy xuống app ở kênh riêng /user/queue/call (xem docs/websocket.md mục 12). Đọc {@code type}:
 * INVITE (có người gọi bạn: đổ chuông), ACCEPTED (cuộc gọi đã được nhận), REJECTED (người nhận từ chối), CANCELLED (người gọi hủy hoặc bị chặn giữa chừng),
 * EXPIRED (hết 60 giây), ENDED (cuộc gọi kết thúc).
 */
public record CallEvent(
        @Schema(description = "Loại sự kiện.", allowableValues = {"INVITE", "ACCEPTED", "REJECTED", "CANCELLED", "EXPIRED", "ENDED"}, example = "INVITE")
        String type,
        @Schema(description = "Mã cuộc gọi.", example = "3f2a9c1e-4b7d-4e0f-8a1b-2c3d4e5f6a7b")
        UUID callId,
        @Schema(description = "Cuộc trò chuyện của hai người.", example = "12")
        Long conversationId,
        @Schema(description = "NGƯỜI KIA từ góc nhìn của người nhận sự kiện: người đang gọi bạn (INVITE) hoặc người bạn đang nói chuyện cùng.")
        PeerResponse peer,
        @Schema(description = "Hết hạn đổ chuông (chỉ có ở INVITE): hiện popup tới lúc này rồi tự tắt.", nullable = true, example = "2026-11-01T09:31:00Z")
        Instant expiresAt,
        @Schema(description = "Thời lượng đã nói chuyện, giây (chỉ có ở ENDED).", nullable = true, example = "738")
        Integer durationSeconds,
        @Schema(description = "Thông tin vào phòng gọi của người nhận sự kiện. CHỈ có ở ACCEPTED gửi cho NGƯỜI GỌI (người được gọi nhận thông tin này ngay trong "
                + "kết quả của API nhận cuộc gọi). Các sự kiện khác là null.", nullable = true)
        RtcCredentialsResponse agora) {
}

package com.pairup.call.dto;

import com.pairup.chat.dto.PeerResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/**
 * Trạng thái một cuộc gọi theo góc nhìn của người đang hỏi. Trả về từ mọi API cuộc gọi.
 * {@code status} là trạng thái HIỆU LỰC: cuộc đang đổ chuông mà đã quá hạn được báo là EXPIRED ngay, không chờ server quét.
 */
public record CallResponse(
        @Schema(description = "Mã cuộc gọi (dùng cho nhận, từ chối, kết thúc và hỏi lại trạng thái).", example = "3f2a9c1e-4b7d-4e0f-8a1b-2c3d4e5f6a7b")
        UUID callId,
        @Schema(description = "Cuộc trò chuyện của hai người.", example = "12")
        Long conversationId,
        @Schema(description = "Trạng thái: RINGING (đang đổ chuông), ACCEPTED (đang gọi), ENDED (đã kết thúc sau khi nhận), REJECTED (người nhận từ chối), "
                + "CANCELLED (người gọi hủy), EXPIRED (hết 60 giây không ai nhận), BUSY (người nhận đang ở cuộc gọi khác, không đổ chuông).",
                allowableValues = {"RINGING", "ACCEPTED", "ENDED", "REJECTED", "CANCELLED", "EXPIRED", "BUSY"}, example = "RINGING")
        String status,
        @Schema(description = "Vai của bạn trong cuộc gọi này: CALLER (người gọi) hoặc CALLEE (người được gọi).", allowableValues = {"CALLER", "CALLEE"}, example = "CALLER")
        String role,
        @Schema(description = "NGƯỜI KIA trong cuộc gọi (để hiện tên và ảnh trên màn đang gọi).")
        PeerResponse peer,
        @Schema(description = "Lúc tạo cuộc gọi.", example = "2026-11-01T09:30:00Z")
        Instant createdAt,
        @Schema(description = "Hết hạn đổ chuông (60 giây sau khi tạo). Dùng để vẽ đồng hồ đếm ngược trên màn đang mời.", example = "2026-11-01T09:31:00Z")
        Instant expiresAt,
        @Schema(description = "Lúc người nhận bấm nhận. null nếu chưa ai nhận.", nullable = true, example = "2026-11-01T09:30:12Z")
        Instant acceptedAt,
        @Schema(description = "Lúc cuộc gọi kết thúc (mọi kiểu kết thúc). null nếu chưa kết thúc.", nullable = true, example = "2026-11-01T09:42:30Z")
        Instant endedAt,
        @Schema(description = "Thời lượng đã nói chuyện (giây, tính từ lúc nhận tới lúc kết thúc). null nếu cuộc gọi chưa được nhận hoặc chưa kết thúc.",
                nullable = true, example = "738")
        Integer durationSeconds,
        @Schema(description = "Thông tin vào phòng gọi của BẠN. Chỉ có khi cuộc gọi đang ở trạng thái ACCEPTED (người gọi nhận qua sự kiện WebSocket ACCEPTED "
                + "hoặc gọi GET /api/calls/{callId}); các trạng thái khác là null.", nullable = true)
        RtcCredentialsResponse agora,
        @Schema(description = "Mic của NGƯỜI KIA: true bật, false tắt, null chưa báo lần nào (hoặc cuộc gọi chưa được nhận). Để khôi phục biểu tượng sau khi rớt mạng hoặc mở lại app; "
                + "đang gọi thì theo dõi bằng sự kiện PEER_MEDIA.", nullable = true, example = "false")
        Boolean peerMic,
        @Schema(description = "Camera của NGƯỜI KIA: true bật, false tắt, null chưa báo lần nào (hoặc cuộc gọi chưa được nhận).", nullable = true, example = "true")
        Boolean peerCamera) {
}

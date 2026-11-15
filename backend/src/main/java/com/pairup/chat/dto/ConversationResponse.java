package com.pairup.chat.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** Một dòng của màn Tin nhắn: người kia, tin cuối, số tin chưa đọc, trạng thái bạn bè và chặn. */
public record ConversationResponse(
        @Schema(description = "Mã cuộc trò chuyện. Dùng cho mọi API và tin nhắn WebSocket của cuộc trò chuyện này.", example = "12")
        Long id,
        @Schema(description = "Người kia.")
        PeerResponse peer,
        @Schema(description = "Tin nhắn cuối cùng. null nếu chưa có tin nào.", nullable = true)
        MessageResponse lastMessage,
        @Schema(description = "Số tin CHƯA ĐỌC mà người kia đã gửi cho mình. Hiện chấm đỏ khi lớn hơn 0.", example = "2")
        long unreadCount,
        @Schema(description = "Quan hệ bạn bè. NONE: chưa là bạn (nhắn được, KHÔNG gọi được). REQUEST_SENT: mình đã gửi lời mời. "
                + "REQUEST_RECEIVED: người kia đã gửi lời mời cho mình. FRIENDS: đã là bạn (được mời luyện lại, gọi). "
                + "Dùng để bật hoặc làm mờ nút gọi ở góc phải màn chat.",
                allowableValues = {"NONE", "REQUEST_SENT", "REQUEST_RECEIVED", "FRIENDS"}, example = "NONE")
        String friendStatus,
        @Schema(description = "Trạng thái chặn. NONE: không chặn. BLOCKED_BY_ME: mình đang chặn người kia (hiện nút Bỏ chặn). "
                + "BLOCKED_ME: người kia đang chặn mình (hiện không thể trả lời cuộc trò chuyện này). Khi khác NONE thì không gửi tin được.",
                allowableValues = {"NONE", "BLOCKED_BY_ME", "BLOCKED_ME"}, example = "NONE")
        String blockStatus,
        @Schema(description = "Lúc có tin mới nhất. null nếu chưa có tin nào. Danh sách đã được sắp theo hoạt động mới nhất lên đầu.",
                nullable = true, example = "2026-10-26T08:30:00Z")
        Instant lastMessageAt,
        @Schema(description = "Lúc tạo cuộc trò chuyện.", example = "2026-10-26T08:00:00Z")
        Instant createdAt,
        @Schema(description = "Người kia đang online với MÌNH không (lúc gọi API). `true` chỉ khi đủ bốn điều kiện: hai người là **bạn bè** (`friendStatus = FRIENDS`), "
                + "người kia đang mở app (có kết nối WebSocket), họ **chưa tắt** \"Hiện trạng thái online\" trong Cài đặt, và hai bên không chặn nhau. "
                + "Với người lạ (chưa là bạn) luôn là `false`. Sau đó cập nhật bằng sự kiện WebSocket `PRESENCE` ở `/user/queue/presence`.", example = "true")
        boolean peerOnline) {
}

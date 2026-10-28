package com.pairup.chat.dto;

import com.pairup.chat.entity.DirectMessage;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** Một tin nhắn, dùng chung cho API lịch sử và tin đẩy qua WebSocket. */
public record MessageResponse(
        @Schema(description = "Mã tin, tăng dần theo thời gian ghi. Dùng làm mốc: tin có mã lớn hơn là tin mới hơn.", example = "105")
        Long id,
        @Schema(description = "Mã cuộc trò chuyện chứa tin này.", example = "12")
        Long conversationId,
        @Schema(description = "Mã người gửi. So với mã của mình để biết tin của ai (bên phải hay bên trái màn chat).", example = "3")
        Long senderId,
        @Schema(description = "Nội dung văn bản thuần (1 đến 1000 ký tự). Hiển thị như chữ thường, đừng dựng thành HTML.", example = "Hi, how are you?")
        String content,
        @Schema(description = "Mã do app đặt khi gửi, để app đối chiếu tin vừa gửi với tin server trả về (ACK).", example = "5f8e2c1a-7b3d-4e90-a1c2-9d8e7f6a5b4c")
        String clientMsgId,
        @Schema(description = "Lúc server ghi tin (UTC, ISO-8601).", example = "2026-10-26T08:30:00Z")
        Instant createdAt,
        @Schema(description = "Lúc NGƯỜI NHẬN đọc tin. null nếu chưa đọc. Dùng để hiện dấu đã xem ở tin mình gửi.", nullable = true,
                example = "2026-10-26T08:31:12Z")
        Instant readAt) {

    public static MessageResponse from(DirectMessage m) {
        return new MessageResponse(m.getId(), m.getConversationId(), m.getSenderId(), m.getContent(),
                m.getClientMsgId(), m.getCreatedAt(), m.getReadAt());
    }
}

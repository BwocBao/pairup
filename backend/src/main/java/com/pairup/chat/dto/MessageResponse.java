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
        @Schema(description = "Nội dung văn bản thuần (1 đến 1000 ký tự). Hiển thị như chữ thường, đừng dựng thành HTML. Rỗng với tin ảnh (`type = IMAGE`) và tin đã thu hồi (`deleted = true`).", example = "Hi, how are you?")
        String content,
        @Schema(description = "Mã do app đặt khi gửi, để app đối chiếu tin vừa gửi với tin server trả về (ACK).", example = "5f8e2c1a-7b3d-4e90-a1c2-9d8e7f6a5b4c")
        String clientMsgId,
        @Schema(description = "Lúc server ghi tin (UTC, ISO-8601).", example = "2026-10-26T08:30:00Z")
        Instant createdAt,
        @Schema(description = "Lúc NGƯỜI NHẬN đọc tin. null nếu chưa đọc. Dùng để hiện dấu đã xem ở tin mình gửi.", nullable = true,
                example = "2026-10-26T08:31:12Z")
        Instant readAt,
        @Schema(description = "Loại tin: `TEXT` (tin chữ, đọc `content`) hoặc `IMAGE` (tin ảnh, đọc `imageUrl`). Tin đã thu hồi giữ nguyên loại cũ nhưng `deleted = true` và không có nội dung.",
                allowableValues = {"TEXT", "IMAGE"}, example = "TEXT")
        String type,
        @Schema(description = "Đường dẫn ảnh của tin `IMAGE` (app tải trực tiếp từ đây, ví dụ bằng Glide). null với tin chữ và tin đã thu hồi.", nullable = true,
                example = "https://res.cloudinary.com/demo/image/upload/v1730000000/pairup/chat/12/9f1c.jpg")
        String imageUrl,
        @Schema(description = "Lúc tin được sửa gần nhất (UTC). null nếu chưa sửa; có giá trị thì hiện nhãn \"đã chỉnh sửa\".", nullable = true, example = "2026-10-26T08:35:00Z")
        Instant editedAt,
        @Schema(description = "`true` nếu người gửi đã thu hồi tin: hiện \"Tin nhắn đã được thu hồi\" thay cho nội dung. Tin vẫn nằm trong lịch sử (giữ vị trí) nhưng không còn nội dung hay ảnh.", example = "false")
        boolean deleted) {

    /**
     * Dựng từ dòng CSDL. Tin đã thu hồi LUÔN bị che nội dung và ảnh ở đây dù trong CSDL còn giữ (khi tin bị báo cáo, để admin xem bằng chứng):
     * người dùng không bao giờ nhận lại nội dung đã thu hồi qua bất kỳ API hay sự kiện nào. {@code original_content} cũng không bao giờ ra khỏi lớp này.
     */
    public static MessageResponse from(DirectMessage m) {
        boolean deleted = m.isDeleted();
        return new MessageResponse(m.getId(), m.getConversationId(), m.getSenderId(), deleted ? "" : m.getContent(),
                m.getClientMsgId(), m.getCreatedAt(), m.getReadAt(), m.getType(), deleted ? null : m.getImageUrl(), m.getEditedAt(), deleted);
    }
}

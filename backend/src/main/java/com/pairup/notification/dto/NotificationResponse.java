package com.pairup.notification.dto;

import com.pairup.chat.dto.PeerResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * Một thông báo trong màn Thông báo. App tự dựng câu chữ và nút từ {@code type}:
 * FRIEND_REQUEST (A muốn kết bạn; còn nút Chấp nhận / Từ chối khi {@code resolved} = false), FRIEND_ACCEPTED (hai bạn đã là bạn),
 * FRIEND_DECLINED (A đã từ chối kết bạn), MISSED_CALL (cuộc gọi lỡ từ A, nút "Mời luyện lại" = gọi lại; chỉ hiện khi {@code resolved} = false,
 * và mỗi cuộc trò chuyện chỉ còn nút ở cuộc gọi lỡ mới nhất), LEVEL_UP (hệ thống tự nâng trình độ, kèm {@code fromLevel} và {@code toLevel}; không có người gây ra).
 */
public record NotificationResponse(
        @Schema(description = "Mã thông báo (dùng để đánh dấu đã đọc và để phân trang).", example = "58")
        Long id,
        @Schema(description = "Loại thông báo.", allowableValues = {"FRIEND_REQUEST", "FRIEND_ACCEPTED", "FRIEND_DECLINED", "MISSED_CALL", "LEVEL_UP"}, example = "MISSED_CALL")
        String type,
        @Schema(description = "Người gây ra thông báo (người mời kết bạn, người gọi lỡ...). null nếu người đó đã xóa tài khoản.", nullable = true)
        PeerResponse actor,
        @Schema(description = "Cuộc trò chuyện liên quan: dùng để mở màn chat và gọi các API kết bạn (`.../friend-request/accept|decline`) hoặc gọi lại (`.../call`).",
                nullable = true, example = "12")
        Long conversationId,
        @Schema(description = "Đã xử lý xong. Với FRIEND_REQUEST: `true` thì ẨN nút Chấp nhận / Từ chối (đã trả lời, hoặc hai người đã thành bạn). Với MISSED_CALL: `true` thì ẨN nút Mời luyện lại (hai người đã liên lạc được, hoặc đã có cuộc gọi lỡ mới hơn).", example = "false")
        boolean resolved,
        @Schema(description = "Đã đọc. `false` thì vẽ nền xanh và tính vào số chưa đọc.", example = "false")
        boolean read,
        @Schema(description = "Chỉ có ở `LEVEL_UP`: trình độ trước khi nâng (ví dụ \"B1\"). null với các loại khác.", nullable = true, example = "B1")
        String fromLevel,
        @Schema(description = "Chỉ có ở `LEVEL_UP`: trình độ mới (ví dụ \"B2\"), hiện \"B1 → B2\" cùng nút xem tiến độ. null với các loại khác.", nullable = true, example = "B2")
        String toLevel,
        @Schema(description = "Lúc tạo thông báo. App nhóm theo ngày (Hôm nay, Hôm qua, Cũ hơn) từ trường này.", example = "2026-11-01T09:30:00Z")
        Instant createdAt) {
}

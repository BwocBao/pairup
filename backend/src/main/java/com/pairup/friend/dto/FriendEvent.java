package com.pairup.friend.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Sự kiện kết bạn đẩy xuống app ở kênh riêng /user/queue/friend (xem docs/websocket.md). Đọc {@code type}:
 * FRIEND_REQUEST (người kia muốn kết bạn: hiện popup Chấp nhận / Từ chối), FRIEND_ACCEPTED (hai bạn đã là bạn), FRIEND_DECLINED (người kia từ chối).
 */
public record FriendEvent(
        @Schema(description = "Loại sự kiện.", allowableValues = {"FRIEND_REQUEST", "FRIEND_ACCEPTED", "FRIEND_DECLINED"}, example = "FRIEND_REQUEST")
        String type,
        @Schema(description = "Cuộc trò chuyện của hai người (dùng để mở màn chat và gọi các API kết bạn).", example = "12")
        Long conversationId,
        @Schema(description = "NGƯỜI KIA từ góc nhìn của người nhận: người gửi lời mời (FRIEND_REQUEST), người vừa thành bạn (FRIEND_ACCEPTED), "
                + "hoặc người đã từ chối (FRIEND_DECLINED).")
        FriendUserResponse user) {

    public static FriendEvent of(String type, Long conversationId, FriendUserResponse user) {
        return new FriendEvent(type, conversationId, user);
    }
}

package com.pairup.friend.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** "Người kia" trong một sự kiện kết bạn: đủ để hiện popup "A muốn kết bạn" (tên và ảnh). */
public record FriendUserResponse(
        @Schema(description = "Mã người dùng.", example = "7")
        Long id,
        @Schema(description = "Tên hiển thị.", example = "Trần Bình")
        String displayName,
        @Schema(description = "Đường dẫn ảnh đại diện. null nếu chưa có (app hiện ảnh mặc định).", nullable = true,
                example = "https://res.cloudinary.com/demo/image/upload/v1712345678/pairup-dev/avatars/7.jpg")
        String avatarUrl) {
}

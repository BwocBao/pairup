package com.pairup.progress.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Người đã cùng luyện trong một buổi luyện với người. */
public record PracticePeerResponse(
        @Schema(description = "Mã người dùng của người cùng luyện.", example = "7")
        Long id,
        @Schema(description = "Tên hiển thị.", example = "Linh")
        String displayName,
        @Schema(description = "Đường dẫn ảnh đại diện. null nếu chưa có (app hiện ảnh mặc định).", nullable = true,
                example = "https://res.cloudinary.com/demo/image/upload/v1712345678/pairup-dev/avatars/7.jpg")
        String avatarUrl) {
}

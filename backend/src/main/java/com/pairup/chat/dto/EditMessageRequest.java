package com.pairup.chat.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Nội dung mới khi sửa một tin chữ của mình. */
public record EditMessageRequest(
        @Schema(description = "Nội dung mới, 1 đến 1000 ký tự (cắt khoảng trắng hai đầu, không chứa ký tự NUL). Giống hệt nội dung hiện tại thì không làm gì.",
                example = "Hi, how are you today?")
        String content) {
}

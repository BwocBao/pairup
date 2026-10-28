package com.pairup.chat.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Kết quả báo đã đọc. */
public record MarkReadResponse(
        @Schema(description = "Số tin vừa được đánh dấu đã đọc. 0 nếu trước đó đã đọc hết (gọi lặp lại vô hại).", example = "3")
        int readCount) {
}

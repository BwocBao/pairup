package com.pairup.chat.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** Dữ liệu client gửi khi báo ĐÃ ĐỌC. */
public record MarkReadRequest(
        @Schema(description = "Mã tin MỚI NHẤT mà người dùng đã thấy. Mọi tin của người kia có mã không lớn hơn mã này được đánh dấu đã đọc.",
                example = "105")
        @NotNull @Positive Long upToMessageId) {
}

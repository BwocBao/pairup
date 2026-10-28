package com.pairup.chat.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** Dữ liệu client gửi khi MỞ cuộc trò chuyện với một người (API tạm cho giai đoạn phát triển, xem ConversationService.open). */
public record OpenConversationRequest(
        @Schema(description = "Mã người dùng muốn nhắn tin.", example = "7")
        @NotNull @Positive Long userId) {
}

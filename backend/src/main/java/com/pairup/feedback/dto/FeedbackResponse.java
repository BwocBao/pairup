package com.pairup.feedback.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Kết quả gửi góp ý. */
public record FeedbackResponse(
        @Schema(description = "Mã góp ý vừa ghi (để tham chiếu khi hỏi lại nhóm phát triển).", example = "58")
        Long id) {
}

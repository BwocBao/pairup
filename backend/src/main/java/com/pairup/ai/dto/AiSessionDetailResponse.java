package com.pairup.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Chi tiết một buổi luyện để xem lại hội thoại. */
public record AiSessionDetailResponse(
        @Schema(description = "Thông tin buổi luyện (chủ đề, trạng thái, thời gian).")
        AiSessionResponse session,
        @Schema(description = "Các lượt hội thoại, theo thứ tự từ đầu đến cuối.")
        List<AiTurnResponse> turns) {
}

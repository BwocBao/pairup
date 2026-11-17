package com.pairup.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import tools.jackson.databind.JsonNode;

/** Một lượt hội thoại trong buổi: câu người học nói, lời đáp của AI, thẻ sửa lỗi (nếu có). */
public record AiTurnResponse(
        @Schema(description = "Thứ tự lượt trong buổi, bắt đầu từ 0.", example = "0")
        int turnIndex,
        @Schema(description = "Câu người học đã nói (đã ra chữ). null nếu buổi đã bị xóa nội dung.", nullable = true, example = "I would like a coffee please")
        String learnerText,
        @Schema(description = "Lời đáp của gia sư AI. null nếu AI chưa đáp xong hoặc nội dung đã bị xóa.", nullable = true)
        String aiReply,
        @Schema(description = "Thẻ sửa lỗi của lượt này (`has_error`, `error_count`, `corrected`, `explanation_vi`...); null nếu chưa có hoặc không có lỗi.",
                nullable = true, type = "object")
        JsonNode correction) {
}

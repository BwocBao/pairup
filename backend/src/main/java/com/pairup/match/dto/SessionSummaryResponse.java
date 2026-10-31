package com.pairup.match.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/** Kết quả một buổi luyện đã kết thúc (màn kết thúc buổi: thời lượng, nút Lưu bạn luyện, báo cáo, chặn). */
public record SessionSummaryResponse(
        @Schema(description = "Mã buổi luyện.", example = "3f2a9c1e-4b7d-4e0f-8a1b-2c3d4e5f6a7b")
        UUID sessionId,
        @Schema(description = "Lý do kết thúc: END, NEXT hoặc DISCONNECT.", allowableValues = {"END", "NEXT", "DISCONNECT"}, example = "END")
        String reason,
        @Schema(description = "Thời lượng buổi, giây. Từ 30 giây trở lên mới được tính vào mục tiêu hôm nay của cả hai.", example = "245")
        int durationSeconds,
        @Schema(description = "Mã cuộc trò chuyện của hai người (dùng cho nút \"Lưu bạn luyện\": POST /api/conversations/{id}/friend-request).", example = "12")
        Long conversationId) {
}

package com.pairup.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Bắt đầu một buổi luyện với gia sư AI. Chỉ `scenario` là bắt buộc. */
public record StartSessionRequest(
        @Schema(description = "Mã chủ đề (lấy từ `GET /api/ai/scenarios` hoặc `.../recommended`). Chủ đề đã bị ẩn coi như không tồn tại (404).", example = "ordering_food")
        String scenario,
        @Schema(description = "Cách sửa lỗi: `IMMEDIATE` (sửa ngay sau mỗi câu) hoặc `END` (gom lại, xem ở bản nhận xét cuối buổi). Bỏ trống = `END`.",
                nullable = true, example = "END")
        String correctionMode,
        @Schema(description = "`TURN` (bấm nói từng lượt, mặc định) hoặc `HANDSFREE` (rảnh tay; **chưa hỗ trợ**, gửi lên sẽ bị từ chối 400 `MODE_NOT_SUPPORTED`).",
                nullable = true, example = "TURN")
        String mode) {
}

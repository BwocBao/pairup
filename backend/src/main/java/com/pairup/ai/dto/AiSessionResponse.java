package com.pairup.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/** Một buổi luyện với gia sư AI (dùng cho danh sách, kết quả kết thúc buổi và phần đầu của chi tiết). */
public record AiSessionResponse(
        @Schema(description = "Mã buổi luyện.")
        UUID id,
        @Schema(description = "Mã chủ đề.", example = "ordering_food")
        String scenarioId,
        @Schema(description = "Tên chủ đề (tiếng Anh).", example = "Ordering food")
        String scenarioTitle,
        @Schema(description = "Mức khó của chủ đề, A1 đến C2.", example = "A2")
        String scenarioLevel,
        @Schema(description = "true nếu buổi này được TÍNH vào tiến độ lên trình độ (mức chủ đề bằng hoặc cao hơn trình độ của bạn LÚC BẮT ĐẦU buổi).", example = "true")
        boolean countsForLevel,
        @Schema(description = "`TURN` hoặc `HANDSFREE`.", example = "TURN")
        String mode,
        @Schema(description = "`IMMEDIATE` hoặc `END`.", example = "END")
        String correctionMode,
        @Schema(description = "`ACTIVE` (đang luyện), `ENDED` (đã kết thúc), `ABANDONED` (server tự đóng vì không hoạt động quá lâu hoặc tài khoản bị khóa).", example = "ENDED")
        String status,
        @Schema(description = "Giờ bắt đầu (UTC).")
        Instant startedAt,
        @Schema(description = "Giờ kết thúc (UTC); null khi buổi còn đang chạy.", nullable = true)
        Instant endedAt,
        @Schema(description = "Tổng số giây người học đã nói. Chỉ có giá trị thật sau khi buổi kết thúc (đang chạy thì là 0).", example = "184")
        int speakingSeconds,
        @Schema(description = "Số lượt nói. Chỉ có giá trị thật sau khi buổi kết thúc (đang chạy thì là 0).", example = "12")
        int turnCount,
        @Schema(description = "Mã buổi cũ mà buổi này TIẾP TỤC (`POST /api/ai/sessions/{id}/resume`); null với buổi bắt đầu mới.", nullable = true)
        UUID resumedFromId) {
}

package com.pairup.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/**
 * Bộ nhớ gia sư về người học: những gì gia sư "nhớ" giữa các buổi để cá nhân hóa buổi sau. Người dùng xem và xóa được. Chưa có bộ nhớ thì {@code summary} và {@code updatedAt} là null
 * và các danh sách rỗng.
 */
public record AiMemoryResponse(
        @Schema(description = "Người dùng có đang bật \"Cho AI nhớ buổi trước\" (cài đặt Quyền riêng tư) không. Tắt thì gia sư không dùng và không cập nhật bộ nhớ (dữ liệu cũ vẫn còn tới khi xóa).", example = "true")
        boolean enabled,
        @Schema(description = "Ghi chú của gia sư về người học (TIẾNG ANH, tối đa khoảng 120 từ). null khi chưa có bộ nhớ.", nullable = true,
                example = "The learner enjoys travel topics and often forgets articles before singular nouns.")
        String summary,
        @Schema(description = "Lỗi hay mắc (tối đa 5, tiếng Anh). Rỗng khi chưa có.", example = "[\"missing articles\"]")
        List<String> frequentErrors,
        @Schema(description = "Từ vựng nên ôn (tối đa 8). Rỗng khi chưa có.", example = "[\"itinerary\"]")
        List<String> vocabToReview,
        @Schema(description = "Chủ đề người học thích (tối đa 5). Rỗng khi chưa có.", example = "[\"travel\"]")
        List<String> interests,
        @Schema(description = "Lúc cập nhật gần nhất (ISO-8601, UTC). null khi chưa có bộ nhớ.", nullable = true, example = "2026-11-18T10:15:30Z")
        Instant updatedAt) {
}

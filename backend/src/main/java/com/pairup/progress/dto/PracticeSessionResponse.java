package com.pairup.progress.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * Một buổi luyện đã kết thúc trong ngày. kind = AI thì có topic (chủ đề) và peer = null; kind = HUMAN thì có peer (người cùng luyện)
 * và topic = null.
 */
public record PracticeSessionResponse(
        @Schema(description = "Mã dòng nhật ký, dùng làm khóa cho danh sách.", example = "31")
        Long id,
        @Schema(description = "Loại buổi luyện: AI (với gia sư AI) hoặc HUMAN (với người).", allowableValues = {"AI", "HUMAN"}, example = "AI")
        String kind,
        @Schema(description = "Chủ đề đã luyện. Chỉ có khi kind = AI, còn lại là null.", nullable = true, example = "Gọi món ở nhà hàng")
        String topic,
        @Schema(description = "Người đã cùng luyện. Chỉ có khi kind = HUMAN, còn lại là null (cũng null nếu người kia đã xóa tài khoản).", nullable = true)
        PracticePeerResponse peer,
        @Schema(description = "Thời lượng buổi luyện, tính bằng giây (hiện thành 4' bằng cách làm tròn xuống phút, hoặc 45\" nếu dưới một phút).", example = "240")
        int durationSeconds,
        @Schema(description = "Thời điểm bắt đầu (UTC, ISO-8601). Đổi sang giờ máy để hiện giờ luyện.", example = "2026-10-29T13:41:00Z")
        Instant startedAt) {
}

package com.pairup.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Một trang lịch sử buổi luyện với AI. */
public record AiSessionPageResponse(
        @Schema(description = "Các buổi chưa bị xóa, MỚI NHẤT Ở ĐẦU (kể cả buổi đang chạy nếu có). Rỗng khi chưa luyện lần nào.")
        List<AiSessionResponse> items,
        @Schema(description = "Còn trang cũ hơn nữa không. true thì gọi tiếp với `before` = `startedAt` của buổi CUỐI trang này.", example = "true")
        boolean hasMore) {
}

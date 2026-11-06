package com.pairup.history.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Một trang lịch sử các buổi luyện với người. */
public record MatchHistoryPageResponse(
        @Schema(description = "Các buổi đã kết thúc, MỚI NHẤT Ở ĐẦU. Rỗng khi chưa luyện với ai.")
        List<MatchHistoryItemResponse> items,
        @Schema(description = "Còn trang cũ hơn nữa không. true thì gọi tiếp với `before` = `startedAt` của buổi CUỐI trang này.", example = "true")
        boolean hasMore) {
}

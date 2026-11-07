package com.pairup.admin.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Một trang danh sách người dùng. */
public record AdminUserPageResponse(
        @Schema(description = "Người dùng của trang này, MỚI TẠO NHẤT Ở ĐẦU (mã lớn trước). Rỗng khi không có ai khớp bộ lọc.")
        List<AdminUserSummaryResponse> items,
        @Schema(description = "Còn trang sau nữa không. true thì gọi tiếp với `before` = `id` của người CUỐI trang này.", example = "true")
        boolean hasMore) {
}

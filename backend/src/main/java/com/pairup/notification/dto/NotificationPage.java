package com.pairup.notification.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Một trang thông báo, mới nhất trước. */
public record NotificationPage(
        @Schema(description = "Các thông báo của trang này, MỚI NHẤT TRƯỚC.")
        List<NotificationResponse> items,
        @Schema(description = "true nếu còn thông báo cũ hơn (gọi tiếp với before = mã của thông báo CUỐI danh sách).", example = "false")
        boolean hasMore,
        @Schema(description = "Tổng số thông báo CHƯA ĐỌC của bạn (toàn bộ, không phụ thuộc trang hay bộ lọc). Dùng cho chấm đỏ / số trên biểu tượng.", example = "3")
        long unreadCount) {
}

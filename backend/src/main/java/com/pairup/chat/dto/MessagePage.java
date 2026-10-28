package com.pairup.chat.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Một trang tin nhắn. */
public record MessagePage(
        @Schema(description = "Các tin. Khi tải lịch sử (mặc định hoặc dùng before): MỚI NHẤT TRƯỚC. Khi lấy bù (dùng after): CŨ NHẤT TRƯỚC.")
        List<MessageResponse> messages,
        @Schema(description = "true nếu còn tin nữa chưa trả (gọi tiếp với before = mã tin cuối danh sách, hoặc after = mã tin cuối danh sách khi lấy bù).",
                example = "false")
        boolean hasMore) {
}

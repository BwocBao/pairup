package com.pairup.admin.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Số liệu tổng hợp về một người dùng (để admin đánh giá khi xử lý báo cáo). */
public record AdminUserStatsResponse(
        @Schema(description = "Tổng số GIÂY đã luyện từ trước đến nay (AI và người).", example = "90000")
        long totalSeconds,
        @Schema(description = "Số buổi ghép cặp đã kết thúc.", example = "12")
        long matchSessions,
        @Schema(description = "Số người đang là bạn.", example = "3")
        long friends,
        @Schema(description = "Số báo cáo NHẬN về (người này bị báo cáo).", example = "4")
        long reportsReceived,
        @Schema(description = "Số người KHÁC NHAU đã báo cáo người này (chỉ số quan trọng hơn tổng số báo cáo).", example = "3")
        long distinctReporters,
        @Schema(description = "Số báo cáo người này đã GỬI đi.", example = "1")
        long reportsSent) {
}

package com.pairup.admin.report.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Một trang danh sách báo cáo. */
public record AdminReportPageResponse(
        @Schema(description = "Báo cáo của trang này. Báo cáo CHỜ XỬ LÝ nằm trước, sắp theo số người khác nhau đã báo cáo (nhiều trước), rồi điểm AI (cao trước, "
                + "chưa có điểm xếp sau), rồi cũ trước. Báo cáo đã xử lý xếp sau, mới xử lý trước.")
        List<AdminReportSummaryResponse> items,
        @Schema(description = "Số trang hiện tại (bắt đầu từ 0).", example = "0")
        int page,
        @Schema(description = "Còn trang sau nữa không.", example = "false")
        boolean hasMore,
        @Schema(description = "Tổng số báo cáo khớp bộ lọc (mọi trang cộng lại).", example = "1")
        long total) {
}

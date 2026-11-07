package com.pairup.admin.metrics.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** An toàn cộng đồng trong N ngày gần nhất: báo cáo và khóa tài khoản. */
public record AdminSafetyMetricsResponse(
        @Schema(description = "Số ngày gần nhất được tính.", example = "30")
        int days,
        @Schema(description = "Số báo cáo gửi trong khoảng, theo lý do. Luôn có đủ bốn khóa INSULT, HARASSMENT, SPAM, OTHER (không có thì là 0).",
                example = "{\"INSULT\": 4, \"HARASSMENT\": 2, \"SPAM\": 7, \"OTHER\": 1}")
        Map<String, Long> reportsByReason,
        @Schema(description = "Số báo cáo gửi trong khoảng, theo trạng thái xử lý hiện tại. Luôn có đủ ba khóa PENDING, RESOLVED, IGNORED.",
                example = "{\"PENDING\": 5, \"RESOLVED\": 6, \"IGNORED\": 3}")
        Map<String, Long> reportsByStatus,
        @Schema(description = "Số lần khóa tài khoản mỗi ngày (giờ Việt Nam), CŨ ĐẾN MỚI, đủ mọi ngày trong khoảng. Lấy từ nhật ký thao tác của admin.")
        List<DayCount> bannedByDay) {

    /** Số lần khóa trong một ngày. */
    public record DayCount(
            @Schema(description = "Ngày (giờ Việt Nam).", example = "2026-11-06")
            LocalDate date,
            @Schema(description = "Số tài khoản bị khóa trong ngày.", example = "2")
            long count) {
    }
}

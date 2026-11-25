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
        List<DayCount> bannedByDay,
        @Schema(description = "Số báo cáo gửi mỗi ngày (giờ Việt Nam), CŨ ĐẾN MỚI, đủ mọi ngày trong khoảng (ngày trống là 0).")
        List<DayCount> reportsByDay,
        @Schema(description = "Kết quả chấm điểm độc hại tự động (ml-service) của các báo cáo gửi trong khoảng. Gợi ý, không phải quyết định.")
        AiTriage ai) {

    /** Số lần khóa hoặc số báo cáo trong một ngày (dùng cho `bannedByDay` và `reportsByDay`). */
    public record DayCount(
            @Schema(description = "Ngày (giờ Việt Nam).", example = "2026-11-06")
            LocalDate date,
            @Schema(description = "Số tài khoản bị khóa (hoặc số báo cáo) trong ngày.", example = "2")
            long count) {
    }

    /**
     * Chấm điểm độc hại tự động cho báo cáo (xem docs/ml-service.md). Chỉ báo cáo theo cuộc trò chuyện được chấm, và chỉ khi bật ml-service,
     * nên báo cáo chưa chấm (NONE) là bình thường. Các tỉ lệ là số từ 0 đến 1, null khi chưa có mẫu.
     */
    public record AiTriage(
            @Schema(description = "Số báo cáo đã chấm xong (ai_status = DONE).", example = "40")
            long done,
            @Schema(description = "Số báo cáo đang chờ chấm.", example = "1")
            long pending,
            @Schema(description = "Số báo cáo chấm LỖI (ml-service không trả lời sau 4 lần thử). Admin chấm lại được ở chi tiết báo cáo hoặc trang Báo cáo.", example = "2")
            long failed,
            @Schema(description = "Số báo cáo chưa chấm vì không có tin chữ để chấm, hoặc được gửi khi chưa bật ml-service.", example = "5")
            long none,
            @Schema(description = "Số báo cáo đã chấm xong mà kết luận là TOXIC.", example = "12")
            long toxicReports,
            @Schema(description = "TỈ LỆ BÁO CÁO bị chấm TOXIC: `toxicReports` chia cho `done`. Null nếu chưa chấm báo cáo nào.", nullable = true, example = "0.3")
            Double toxicReportRate,
            @Schema(description = "Tổng số tin của người bị báo cáo đã được chấm (cộng các báo cáo đã chấm xong). Báo cáo chấm trước khi có số đếm này không được cộng.", example = "380")
            long scoredMessages,
            @Schema(description = "Trong đó số tin bị coi là độc hại (vượt ngưỡng của ngôn ngữ đó).", example = "25")
            long toxicMessages,
            @Schema(description = "TỈ LỆ TIN BỊ CHẤM ĐỘC HẠI: `toxicMessages` chia cho `scoredMessages`. Chỉ tính trên tin của người bị báo cáo trong các cuộc trò chuyện đã bị báo cáo, nên KHÔNG phải tỉ lệ độc hại của toàn bộ chat. Null nếu chưa chấm tin nào.", nullable = true, example = "0.066")
            Double toxicMessageRate) {
    }
}

package com.pairup.admin.metrics.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;

/** Số liệu theo ngày (giờ Việt Nam) để vẽ biểu đồ. */
public record AdminDailyMetricsResponse(
        @Schema(description = "Mỗi ngày một phần tử, CŨ ĐẾN MỚI, đủ mọi ngày trong khoảng (ngày không có gì thì toàn số 0). Phần tử cuối là hôm nay.")
        List<Day> days) {

    /** Số liệu của một ngày. */
    public record Day(
            @Schema(description = "Ngày (giờ Việt Nam).", example = "2026-11-06")
            LocalDate date,
            @Schema(description = "Số tài khoản mới tạo trong ngày.", example = "8")
            long newUsers,
            @Schema(description = "Số người hoạt động trong ngày (có luyện nói ít nhất một buổi).", example = "31")
            long activeUsers,
            @Schema(description = "Số buổi luyện với người (ghép cặp hoặc gọi bạn) của mọi người cộng lại. Một buổi tính cho từng người tham gia.", example = "40")
            long sessionsHuman,
            @Schema(description = "Số buổi luyện với gia sư AI của mọi người cộng lại. Hiện là 0 (chưa có gia sư AI).", example = "0")
            long sessionsAi,
            @Schema(description = "Tổng số phút nói với người của mọi người cộng lại (làm tròn một chữ số thập phân).", example = "412.5")
            double minutesHuman,
            @Schema(description = "Tổng số phút nói với AI của mọi người cộng lại. Hiện là 0.", example = "0")
            double minutesAi) {
    }
}

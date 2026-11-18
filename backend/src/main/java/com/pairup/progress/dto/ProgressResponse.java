package com.pairup.progress.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Dữ liệu của màn Tiến bộ. */
public record ProgressResponse(
        @Schema(description = "Chuỗi ngày luyện liên tiếp (giống `GET /api/goals/today`).")
        StreakResponse streak,
        @Schema(description = "Tiến độ mục tiêu của hôm nay.")
        ProgressTodayResponse today,
        @Schema(description = "Tổng thời gian đã nói theo tuần, tháng và tất cả.")
        ProgressTotalsResponse totals,
        @Schema(description = "Biểu đồ: mỗi ngày một cột, CŨ NHẤT Ở ĐẦU, đủ `days` ngày kết thúc ở hôm nay (ngày không luyện có 0 giây).")
        List<ProgressDayResponse> chart,
        @Schema(description = "Tiến độ lên trình độ kế tiếp, kèm từng điều kiện.")
        LevelProgressResponse level,
        @Schema(description = "Kỹ năng so với tuần trước: điểm trung bình ngữ pháp, từ vựng, lưu loát, phát âm của các buổi luyện với gia sư AI có điểm, tuần này so với tuần trước. Chưa có buổi AI nào thì các số là null.")
        ProgressSkillsResponse skills,
        @Schema(description = "Kỹ năng trung bình (màn Hồ sơ): điểm trung bình ngữ pháp, từ vựng, lưu loát, phát âm của các buổi AI có điểm gần đây nhất (mặc định 10 buổi). Chưa có buổi nào thì các số là null và `sessions` là 0.")
        AverageSkillsResponse averageSkills) {
}

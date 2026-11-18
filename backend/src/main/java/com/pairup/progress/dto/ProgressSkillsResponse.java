package com.pairup.progress.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;

/**
 * "Kỹ năng so với tuần trước" của màn Tiến bộ: điểm thành phần trung bình của các buổi luyện với gia sư AI có điểm, tuần này so với tuần trước.
 * Tuần tính từ thứ Hai theo giờ Việt Nam (cùng quy ước với `totals.week`); tuần này là từ thứ Hai đến lúc gọi API, tuần trước là cả tuần liền trước.
 */
public record ProgressSkillsResponse(
        @Schema(description = "Ngữ pháp.")
        Skill grammar,
        @Schema(description = "Từ vựng.")
        Skill vocabulary,
        @Schema(description = "Lưu loát (tốc độ nói và độ dài câu).")
        Skill fluency,
        @Schema(description = "Phát âm: chỉ là ƯỚC LƯỢNG từ độ tin cậy nhận dạng giọng nói; null khi app không gửi độ tin cậy.")
        Skill pronunciation,
        @Schema(description = "Số buổi AI có điểm kết thúc trong tuần này (làm cơ sở cho số trung bình).", example = "3")
        int sessionsThisWeek,
        @Schema(description = "Số buổi AI có điểm kết thúc trong tuần trước.", example = "5")
        int sessionsLastWeek,
        @Schema(description = "Thứ Hai đầu tuần này (giờ Việt Nam).")
        LocalDate thisWeekStart,
        @Schema(description = "Thứ Hai đầu tuần trước (giờ Việt Nam).")
        LocalDate lastWeekStart) {

    /**
     * Một kỹ năng. Điểm là số nguyên 0 đến 100 (trung bình rồi làm tròn); {@code change} = {@code thisWeek} trừ {@code lastWeek} (đúng số hiển thị, dương là tiến bộ).
     * Tuần không có điểm nào thì giá trị tuần đó là null, và {@code change} là null khi thiếu một trong hai tuần: app nên ẩn "so với tuần trước" thay vì hiện 0.
     */
    public record Skill(
            @Schema(description = "Điểm trung bình tuần này (0 đến 100); null nếu tuần này chưa có buổi nào có điểm này.", nullable = true, example = "74")
            Integer thisWeek,
            @Schema(description = "Điểm trung bình tuần trước (0 đến 100); null nếu tuần trước không có.", nullable = true, example = "70")
            Integer lastWeek,
            @Schema(description = "Thay đổi điểm so với tuần trước (có thể âm); null nếu thiếu điểm của một trong hai tuần.", nullable = true, example = "4")
            Integer change) {

        /** Làm tròn hai trung bình (null nếu không có mẫu) và tính thay đổi trên chính hai số đã làm tròn. */
        public static Skill of(Double thisAverage, Double lastAverage) {
            Integer now = thisAverage == null ? null : (int) Math.round(thisAverage);
            Integer before = lastAverage == null ? null : (int) Math.round(lastAverage);
            return new Skill(now, before, now == null || before == null ? null : now - before);
        }
    }
}

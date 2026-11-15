package com.pairup.progress.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;

/** Mục tiêu luyện nói hôm nay: dùng cho cả thẻ "Mục tiêu hôm nay" ở Trang chủ và màn hình chi tiết (ba trạng thái). */
public record GoalTodayResponse(
        @Schema(description = "Ngày đang xét, theo giờ Việt Nam (ngày kết thúc lúc 24:00 giờ Việt Nam).", example = "2026-10-29")
        LocalDate date,
        @Schema(description = "Trạng thái để chọn màn hình: NOT_STARTED (chưa luyện giây nào hôm nay), IN_PROGRESS (đã luyện nhưng chưa đủ mục tiêu), "
                + "ACHIEVED (đã đạt mục tiêu).", allowableValues = {"NOT_STARTED", "IN_PROGRESS", "ACHIEVED"}, example = "IN_PROGRESS")
        String state,
        @Schema(description = "Mục tiêu của HÔM NAY, tính bằng phút (5, 10, 15 hoặc 30). Không đổi trong ngày dù người dùng sửa mục tiêu "
                + "(mục tiêu mới áp dụng từ ngày mai).", example = "10")
        int goalMinutes,
        @Schema(description = "Tổng số GIÂY đã luyện hôm nay (AI + người), chỉ tính các buổi đã kết thúc và dài từ 30 giây. "
                + "App tự đổi sang phút để hiện, ví dụ 420 giây là 7 phút; còn lại = goalMinutes x 60 - doneSeconds.", example = "420")
        long doneSeconds,
        @Schema(description = "Chuỗi ngày luyện liên tiếp.")
        StreakResponse streak,
        @Schema(description = "Các buổi đã luyện hôm nay, MỚI NHẤT Ở ĐẦU (tối đa 50). Rỗng khi chưa luyện.")
        List<PracticeSessionResponse> sessions,
        @Schema(description = "Số BẠN BÈ đang online với mình lúc gọi API (đang mở app, chưa tắt \"Hiện trạng thái online\", không chặn nhau). Hiện ở thẻ \"N bạn luyện đang online\". "
                + "Chỉ cập nhật khi tải lại màn.", example = "3")
        long onlineFriends) {
}

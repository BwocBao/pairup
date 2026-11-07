package com.pairup.admin.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/** Chi tiết một người dùng cho admin: hồ sơ, số liệu, thiết bị và thông tin khóa. */
public record AdminUserDetailResponse(
        @Schema(description = "Thông tin cơ bản (giống dòng trong danh sách).")
        AdminUserSummaryResponse user,
        @Schema(description = "Mục tiêu học: DAILY, TRAVEL, WORK, EXAM, FUN.", example = "[\"TRAVEL\"]")
        List<String> goals,
        @Schema(description = "Số phút luyện mỗi ngày đã chọn.", example = "10")
        int dailyGoalMinutes,
        @Schema(description = "Chuỗi ngày luyện hiện tại (đã tính chuỗi đã đứt chưa).", example = "5")
        int streakCurrent,
        @Schema(description = "Kỷ lục chuỗi ngày luyện.", example = "12")
        int streakBest,
        @Schema(description = "Lần đổi trình độ gần nhất (lúc đăng ký nếu chưa đổi).", example = "2026-10-20T08:15:00Z")
        Instant levelChangedAt,
        @Schema(description = "Số liệu tổng hợp.")
        AdminUserStatsResponse stats,
        @Schema(description = "Các thiết bị đã đăng nhập, hoạt động gần nhất trước (tối đa 20).")
        List<AdminDeviceResponse> devices,
        @Schema(description = "Thông tin khóa: chỉ có khi `user.status = BANNED`, ngược lại null.", nullable = true)
        AdminBanInfoResponse ban) {
}

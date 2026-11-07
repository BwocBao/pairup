package com.pairup.admin.metrics.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Số liệu tức thời cho trang tổng quan. */
public record AdminOverviewResponse(
        @Schema(description = "Số người đang online (có kết nối WebSocket đang mở; một người nhiều máy chỉ tính một). Chỉ đếm trên máy chủ đang trả lời.", example = "12")
        long onlineUsers,
        @Schema(description = "Số phiên đang chạy: buổi ghép cặp đang diễn ra cộng cuộc gọi bạn bè đang gọi (đã nhận máy).", example = "3")
        long activeSessions,
        @Schema(description = "Số người đang chờ ghép trong hàng đợi.", example = "2")
        long waitingUsers,
        @Schema(description = "Số báo cáo đang chờ admin xử lý.", example = "5")
        long pendingReports,
        @Schema(description = "Tổng số tài khoản (kể cả admin và tài khoản bị khóa).", example = "250")
        long totalUsers,
        @Schema(description = "Số tài khoản đang bị khóa.", example = "4")
        long bannedUsers) {
}

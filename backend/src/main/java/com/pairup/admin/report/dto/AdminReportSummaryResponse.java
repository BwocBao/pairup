package com.pairup.admin.report.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** Một báo cáo trong danh sách của admin (và là phần đầu của chi tiết báo cáo). */
public record AdminReportSummaryResponse(
        @Schema(description = "Mã báo cáo.", example = "12")
        Long id,
        @Schema(description = "Trạng thái xử lý: `PENDING` (chờ), `RESOLVED` (đã xác nhận vi phạm), `IGNORED` (đã bỏ qua).",
                allowableValues = {"PENDING", "RESOLVED", "IGNORED"}, example = "PENDING")
        String status,
        @Schema(description = "Lý do người dùng chọn.", allowableValues = {"INSULT", "HARASSMENT", "SPAM", "OTHER"}, example = "HARASSMENT")
        String reason,
        @Schema(description = "Mô tả người báo cáo viết thêm; null nếu không viết.", nullable = true, example = "Liên tục nhắn tin thô tục")
        String description,
        @Schema(description = "Lúc gửi báo cáo (UTC).", example = "2026-11-06T14:30:00Z")
        Instant createdAt,
        @Schema(description = "Báo cáo nhắm vào đâu: `SESSION` (một buổi ghép cặp) hoặc `CONVERSATION` (một cuộc trò chuyện, gồm cả cuộc gọi bạn bè).",
                allowableValues = {"SESSION", "CONVERSATION"}, example = "CONVERSATION")
        String targetType,
        @Schema(description = "Mã đích: mã phòng gọi (UUID) nếu `SESSION`, mã cuộc trò chuyện nếu `CONVERSATION` (luôn là chuỗi).", example = "7")
        String targetId,
        @Schema(description = "Người báo cáo.")
        AdminReportPartyResponse reporter,
        @Schema(description = "Người bị báo cáo.")
        AdminReportPartyResponse reported,
        @Schema(description = "Số người KHÁC NHAU từng báo cáo người bị báo cáo này (mọi báo cáo, mọi trạng thái, kể cả báo cáo này). Càng nhiều càng đáng xem trước.",
                example = "3")
        int distinctReporters,
        @Schema(description = "Trạng thái chấm điểm AI: `NONE` (chưa có), `PENDING`, `DONE`, `FAILED`. Hiện luôn là `NONE` (chờ Module 8).",
                allowableValues = {"NONE", "PENDING", "DONE", "FAILED"}, example = "NONE")
        String aiStatus,
        @Schema(description = "Nhãn AI gợi ý; null nếu chưa có. Chỉ để tham khảo, admin quyết định.", nullable = true, example = "TOXIC")
        String aiLabel,
        @Schema(description = "Điểm độc hại từ 0 đến 1; null nếu chưa có.", nullable = true, example = "0.87")
        Double aiScore,
        @Schema(description = "Lý do AI nêu; null nếu chưa có.", nullable = true)
        String aiReason,
        @Schema(description = "Mã admin đã xử lý; null nếu còn chờ.", nullable = true, example = "1")
        Long handledById,
        @Schema(description = "Tên admin đã xử lý; null nếu còn chờ.", nullable = true, example = "Quản trị viên")
        String handledByName,
        @Schema(description = "Lúc xử lý (UTC); null nếu còn chờ.", nullable = true, example = "2026-11-06T15:00:00Z")
        Instant handledAt) {
}

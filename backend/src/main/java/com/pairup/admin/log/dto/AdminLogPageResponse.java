package com.pairup.admin.log.dto;

import com.pairup.admin.audit.AdminAuditService;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/** Một trang nhật ký thao tác của admin. */
public record AdminLogPageResponse(
        @Schema(description = "Các dòng nhật ký của trang này, MỚI NHẤT Ở ĐẦU. Rỗng khi chưa có thao tác nào khớp bộ lọc.")
        List<Entry> items,
        @Schema(description = "Còn trang sau nữa không. true thì gọi tiếp với `before` = `id` của dòng CUỐI trang này.", example = "true")
        boolean hasMore) {

    /** Một thao tác của admin. */
    public record Entry(
            @Schema(description = "Mã dòng nhật ký (tăng dần theo thời gian).", example = "58")
            Long id,
            @Schema(description = "Mã admin đã thao tác.", example = "1")
            Long adminId,
            @Schema(description = "Tên admin đã thao tác.", example = "Quản trị viên")
            String adminName,
            @Schema(description = "Email admin đã thao tác.", example = "admin@pairup.test")
            String adminEmail,
            @Schema(description = "Hành động: `BAN_USER` (khóa), `UNBAN_USER` (mở khóa), `RESOLVE_REPORT` (xác nhận vi phạm), `IGNORE_REPORT` (bỏ qua báo cáo), "
                    + "`CREATE_TOPIC` (thêm chủ đề), `UPDATE_TOPIC` (đổi tên hoặc biểu tượng chủ đề), `HIDE_TOPIC` (ẩn chủ đề), `SHOW_TOPIC` (hiện lại chủ đề), `MOVE_TOPIC` (đổi thứ tự chủ đề), "
                    + "`CREATE_SCENARIO` (thêm kịch bản AI), `UPDATE_SCENARIO` (sửa kịch bản AI), `HIDE_SCENARIO` (ẩn kịch bản), `SHOW_SCENARIO` (hiện lại kịch bản).",
                    allowableValues = {"BAN_USER", "UNBAN_USER", "RESOLVE_REPORT", "IGNORE_REPORT", "CREATE_TOPIC", "UPDATE_TOPIC", "HIDE_TOPIC", "SHOW_TOPIC", "MOVE_TOPIC", "CREATE_SCENARIO", "UPDATE_SCENARIO", "HIDE_SCENARIO", "SHOW_SCENARIO"}, example = "BAN_USER")
            String action,
            @Schema(description = "Loại đối tượng: `USER`, `REPORT`, `TOPIC` hoặc `SCENARIO`.", allowableValues = {"USER", "REPORT", "TOPIC", "SCENARIO"}, example = "USER")
            String targetType,
            @Schema(description = "Mã đối tượng (luôn là chuỗi): mã người dùng, mã báo cáo, mã chủ đề hoặc mã kịch bản.", example = "42")
            String targetId,
            @Schema(description = "Lý do admin nhập; null nếu để trống.", nullable = true, example = "Quấy rối nhiều người")
            String reason,
            @Schema(description = "Địa chỉ IP của admin lúc thao tác; null nếu không xác định.", nullable = true, example = "203.0.113.7")
            String ip,
            @Schema(description = "Lúc thao tác (UTC).", example = "2026-11-06T15:00:00Z")
            Instant createdAt) {

        public static Entry from(AdminAuditService.Entry e) {
            return new Entry(e.id(), e.adminId(), e.adminName(), e.adminEmail(), e.action(), e.targetType(), e.targetId(), e.reason(), e.ip(), e.createdAt());
        }
    }
}

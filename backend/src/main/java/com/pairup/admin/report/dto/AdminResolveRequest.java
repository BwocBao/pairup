package com.pairup.admin.report.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Xác nhận vi phạm một báo cáo: lý do (tùy chọn) và có khóa luôn người bị báo cáo không. */
public record AdminResolveRequest(
        @Schema(description = "Lý do, tối đa 500 ký tự (khoảng trắng hai đầu bị cắt, rỗng coi như không có). Ghi vào nhật ký thao tác. Bỏ trống được.",
                nullable = true, example = "Chat có lời lẽ xúc phạm rõ ràng")
        String reason,
        @Schema(description = "true thì khóa luôn người bị báo cáo trong CÙNG giao dịch (như API khóa tài khoản); bỏ trống hoặc false là chỉ đánh dấu đã xử lý.",
                nullable = true, example = "true")
        Boolean banUser) {
}

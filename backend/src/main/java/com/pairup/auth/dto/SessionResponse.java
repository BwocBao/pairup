package com.pairup.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/**
 * Một thiết bị đang đăng nhập (một dòng của màn "Thiết bị đăng nhập").
 * - familyId    : định danh thiết bị, dùng để gọi DELETE /users/me/sessions/{familyId} đăng xuất nó.
 * - deviceName  : tên thiết bị app gửi lúc đăng nhập (có thể rỗng).
 * - lastActiveAt: lần cuối thiết bị này làm mới token (xấp xỉ "hoạt động lần cuối", chính xác đến cỡ 15 phút).
 * - current     : true nếu đây là thiết bị đang gọi API này ("Thiết bị này" trong giao diện).
 */
public record SessionResponse(
        @Schema(description = "Định danh thiết bị. Dùng để gọi DELETE /api/users/me/sessions/{familyId}.", example = "3f2b8c1e-5a6d-4e7f-9b0a-1c2d3e4f5a6b")
        UUID familyId,
        @Schema(description = "Tên thiết bị app gửi lúc đăng nhập. Có thể null.", example = "Oppo Reno 15")
        String deviceName,
        @Schema(description = "Lần cuối thiết bị này làm mới token (xấp xỉ hoạt động lần cuối, chính xác cỡ 15 phút). Giờ UTC, dạng ISO-8601.", example = "2026-10-25T08:30:00Z")
        Instant lastActiveAt,
        @Schema(description = "true nếu đây là thiết bị đang gọi API này (hiện nhãn Thiết bị này).")
        boolean current) {
}

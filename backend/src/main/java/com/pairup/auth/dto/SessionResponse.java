package com.pairup.auth.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Một thiết bị đang đăng nhập (một dòng của màn "Thiết bị đăng nhập").
 * - familyId    : định danh thiết bị, dùng để gọi DELETE /users/me/sessions/{familyId} đăng xuất nó.
 * - deviceName  : tên thiết bị app gửi lúc đăng nhập (có thể rỗng).
 * - lastActiveAt: lần cuối thiết bị này làm mới token (xấp xỉ "hoạt động lần cuối", chính xác đến cỡ 15 phút).
 * - current     : true nếu đây là thiết bị đang gọi API này ("Thiết bị này" trong giao diện).
 */
public record SessionResponse(UUID familyId, String deviceName, Instant lastActiveAt, boolean current) {
}

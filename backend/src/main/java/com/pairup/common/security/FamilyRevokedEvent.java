package com.pairup.common.security;

import java.util.UUID;

/**
 * Sự kiện: mọi token của MỘT THIẾT BỊ (một "họ" refresh token) vừa bị thu hồi (đăng xuất thiết bị, phát hiện dùng lại
 * refresh token, xóa thiết bị khỏi danh sách...). TokenRevocationService phát sự kiện này ngay sau khi ghi Redis.
 * Nơi nào giữ kết nối kéo dài (WebSocket) lắng nghe để đóng kết nối của thiết bị đó, thay vì chờ kết nối tự hết hạn.
 */
public record FamilyRevokedEvent(UUID familyId) {
}

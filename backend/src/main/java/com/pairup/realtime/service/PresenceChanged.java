package com.pairup.realtime.service;

/**
 * Một người vừa chuyển trạng thái KẾT NỐI: {@code online = true} khi kết nối đầu tiên của họ đăng nhập thành công, {@code online = false} khi kết nối cuối cùng đóng.
 * Chưa tính công tắc riêng tư hay bạn bè (xem PresenceService, PresencePublisher). Phát đồng bộ trong luồng đang xử lý kết nối nên người nghe phải nhẹ (chỉ đặt lịch).
 */
public record PresenceChanged(Long userId, boolean online) {
}

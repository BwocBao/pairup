package com.pairup.chat.service;

/**
 * {@code blockerId} vừa chặn {@code blockedId} trong cuộc trò chuyện {@code conversationId}. Phát ra ĐỒNG BỘ trong giao dịch của việc chặn,
 * để các chức năng khác (hiện là cuộc gọi: chặn thì cuộc đang đổ chuông hoặc đang gọi giữa hai người phải kết thúc) xử lý cùng giao dịch,
 * chặn xong là cuộc gọi cũng đã đóng, không có khoảng hở.
 */
public record UserBlockedEvent(Long blockerId, Long blockedId, Long conversationId) {
}

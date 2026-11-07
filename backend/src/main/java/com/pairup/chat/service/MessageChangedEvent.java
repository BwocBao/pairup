package com.pairup.chat.service;

import com.pairup.chat.dto.MessageResponse;

/**
 * Một tin vừa được SỬA hoặc THU HỒI (phát ra trong giao dịch, DmEventPublisher đẩy xuống app SAU KHI commit, cho cả hai người).
 * {@code message} là trạng thái mới của tin (đã che nội dung nếu thu hồi). {@code deleted} = true là thu hồi, false là sửa.
 */
public record MessageChangedEvent(MessageResponse message, Long senderId, Long recipientId, boolean deleted) {
}

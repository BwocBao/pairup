package com.pairup.chat.service;

import com.pairup.chat.dto.MessageResponse;

/**
 * Sự kiện "vừa ghi một tin" (hoặc nhận lại một tin gửi trùng). DmEventPublisher nhận và đẩy cho người nhận và người gửi
 * SAU KHI giao dịch đã lưu xong, để không đẩy một tin chưa tồn tại trong CSDL (cùng cách với việc gửi email mã xác nhận).
 *
 * duplicate = true: tin này đã được ghi từ lần gửi trước, chỉ xác nhận (ACK) lại cho người gửi, KHÔNG gửi lại cho người nhận.
 */
public record MessageSentEvent(MessageResponse message, Long recipientId, boolean duplicate) {
}

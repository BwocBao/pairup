package com.pairup.chat.service;

/**
 * {@code typingUserId} đang nhập tin trong cuộc trò chuyện {@code conversationId}; {@code recipientId} là người kia, người cần biết.
 * DmEventPublisher đẩy cho người kia (chỉ qua WebSocket, không lưu, không thông báo đẩy FCM).
 */
public record TypingEvent(Long conversationId, Long typingUserId, Long recipientId) {
}

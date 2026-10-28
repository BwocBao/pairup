package com.pairup.chat.service;

/** Sự kiện "{@code readerId} vừa đọc các tin của {@code senderId} tới mã {@code upToMessageId}". Đẩy cho người gửi sau khi lưu xong. */
public record MessagesReadEvent(Long conversationId, Long readerId, Long senderId, Long upToMessageId) {
}

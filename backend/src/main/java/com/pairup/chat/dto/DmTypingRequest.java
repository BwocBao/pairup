package com.pairup.chat.dto;

/**
 * Nội dung app gửi tới /app/dm/typing qua WebSocket khi người dùng đang gõ (gửi lại mỗi khoảng 3 giây nếu còn gõ, đừng gửi mỗi phím).
 * Không có trường người gửi: server lấy từ kết nối đã xác thực.
 */
public record DmTypingRequest(Long conversationId) {
}

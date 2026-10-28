package com.pairup.chat.dto;

/**
 * Nội dung app gửi tới /app/dm/send qua WebSocket. KHÔNG có trường người gửi: server lấy người gửi từ kết nối đã xác thực,
 * nên có gửi thêm trường như senderId cũng bị bỏ qua (không thể mạo danh).
 * - conversationId : cuộc trò chuyện (mình phải thuộc về nó, nếu không báo NOT_FOUND).
 * - clientMsgId    : mã do app đặt cho MỖI tin (UUID là tốt nhất; chữ, số, gạch, tối đa 40 ký tự). Gửi lại cùng mã (mạng chậm,
 *                    thử lại) thì server nhận ra và không tạo tin thứ hai.
 * - content        : nội dung 1 đến 1000 ký tự (khoảng trắng hai đầu được cắt bỏ).
 */
public record DmSendRequest(Long conversationId, String clientMsgId, String content) {
}

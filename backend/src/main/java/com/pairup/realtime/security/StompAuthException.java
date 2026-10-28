package com.pairup.realtime.security;

import org.springframework.messaging.MessagingException;

/**
 * LỖI BẢO MẬT WEBSOCKET
 *
 * Khi ông bảo vệ (StompAuthChannelInterceptor) bắt được lỗi, ổng sẽ ném ra Exception này.
 * Chuỗi thông báo (message) CHÍNH LÀ mã lỗi ngắn gọn để App đọc và tự hiểu.
 * TUYỆT ĐỐI KHÔNG ghi chi tiết nội bộ (như "Token thiếu chữ ký", "Lỗi SQL") vào đây để tránh lộ lọt thông tin.
 *
 * Các mã App cần bắt:
 * - UNAUTHORIZED: Token có vấn đề (thiếu, sai, hết hạn, bị thu hồi).
 * - NOT_CONNECTED: Chưa vẫy tay CONNECT mà đã đòi gửi tin.
 * - FORBIDDEN_DESTINATION: Cố tình đăng ký/gửi tin vào kênh bị cấm.
 * - TOO_MANY_CONNECTIONS: Đăng nhập trên quá nhiều thiết bị cùng lúc.
 */
public class StompAuthException extends MessagingException {

    public StompAuthException(String code) {
        super(code);
    }
}
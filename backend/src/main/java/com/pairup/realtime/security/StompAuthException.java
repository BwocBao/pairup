package com.pairup.realtime.security;

import org.springframework.messaging.MessagingException;

/**
 * Từ chối một khung STOMP. Thông báo (message) CHÍNH LÀ mã lỗi ngắn (ví dụ "UNAUTHORIZED") và là thứ duy nhất được gửi
 * cho app trong khung ERROR (header "message"), nên không đưa chi tiết nội bộ vào đây.
 * Mã đang dùng: UNAUTHORIZED (thiếu/sai/hết hạn/đã thu hồi token), NOT_CONNECTED (gửi khung khi chưa CONNECT),
 * FORBIDDEN_DESTINATION (không được đăng ký/gửi tới kênh đó), TOO_MANY_CONNECTIONS (một người mở quá nhiều kết nối).
 */
public class StompAuthException extends MessagingException {

    public StompAuthException(String code) {
        super(code);
    }
}

package com.pairup.realtime.security;

/**
 * Ổ KHÓA CỬA PHÒNG (Quy tắc đăng ký kênh)
 *
 * Mặc định trong hệ thống này, mọi cánh cửa (kênh /topic, /queue) đều BỊ KHÓA TOANG.
 * Một yêu cầu SUBSCRIBE (xin nghe một kênh) chỉ được duyệt NẾU có ít nhất một ổ khóa (SubscriptionRule)
 * kiểm tra và trả về true (allows).
 *
 * Tại sao lại mặc định khóa?
 * Vì kênh /topic/... giống như loa phường, ai đăng ký cũng nghe được. Nếu lập trình viên tạo kênh mới
 * mà quên cấp quyền, thà khóa chặt luôn (người dùng phàn nàn thì mình mở) còn hơn là vô tình
 * mở toang cho cả thế giới nghe lén tin nhắn nhạy cảm.
 */
public interface SubscriptionRule {

    /**
     * Hàm xét duyệt xem user có được nghe kênh này không.
     * @param destination Chuỗi mà App gửi lên trong khung SUBSCRIBE (Ví dụ: "/user/queue/match")
     */
    boolean allows(StompPrincipal user, String destination);
}
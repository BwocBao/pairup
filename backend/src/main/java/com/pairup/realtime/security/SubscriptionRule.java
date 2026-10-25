package com.pairup.realtime.security;

/**
 * Một quy tắc CHO PHÉP đăng ký (SUBSCRIBE) vào một kênh. Mặc định mọi kênh bị TỪ CHỐI; một đăng ký chỉ được qua nếu
 * có ít nhất một SubscriptionRule (bean của Spring) nói "allows" = true. Nhờ vậy mỗi chức năng sau này tự khai báo kênh của mình
 * mà không phải sửa bộ chặn chung, ví dụ chức năng phòng gọi thêm một quy tắc "chỉ thành viên phòng mới được nghe /topic/room.{id}".
 *
 * Lý do mặc định là từ chối: /topic/... ai đăng ký cũng nghe được, nên kênh nào quên khai báo phải không dùng được
 * thay vì mở toang cho mọi người nghe lén.
 */
public interface SubscriptionRule {

    /** @param destination đúng chuỗi app gửi trong khung SUBSCRIBE, ví dụ "/user/queue/pong" */
    boolean allows(StompPrincipal user, String destination);
}

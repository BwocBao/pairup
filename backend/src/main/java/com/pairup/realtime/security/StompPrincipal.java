package com.pairup.realtime.security;

import com.pairup.common.security.AuthPrincipal;
import java.security.Principal;

/**
 * "Người đang dùng kết nối WebSocket này", được gắn vào kết nối lúc xác thực thành công ở khung CONNECT
 * (StompAuthChannelInterceptor). Từ đó MỌI khung sau trên cùng kết nối đều mang theo người này, nên:
 * - controller nhận được nó qua tham số Principal (không bao giờ lấy "người gửi" từ nội dung tin do app gửi);
 * - SimpMessagingTemplate.convertAndSendToUser(name, ...) tìm đúng kết nối của người đó theo getName().
 *
 * getName() là id người dùng dạng chuỗi (ví dụ "42"). Giữ nguyên AuthPrincipal (userId, họ thiết bị, thời điểm cấp token...)
 * để sổ kết nối biết kết nối này thuộc thiết bị nào và đóng đúng khi thiết bị đó bị thu hồi.
 */
public record StompPrincipal(AuthPrincipal auth) implements Principal {

    @Override
    public String getName() {
        return String.valueOf(auth.userId());
    }

    public Long userId() {
        return auth.userId();
    }
}

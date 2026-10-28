package com.pairup.realtime.security;

import com.pairup.common.security.AuthPrincipal;
import java.security.Principal;

/**
 * THẺ ĐỊNH DANH NHÂN VIÊN (Được gắn vào Session lúc CONNECT)
 *
 * Khi App gửi khung CONNECT kèm Token hợp lệ, hệ thống sẽ in ra cái thẻ này và "đeo" vào đường ống kết nối.
 * Từ đó về sau, MỌI tin nhắn App gửi lên đều sẽ mang theo cái thẻ này.
 * Nhờ vậy:
 * - Code xử lý (Controller) không bao giờ phải tin tưởng vào "ID người gửi" do App tự khai (App có thể khai láo).
 * - Controller chỉ cần nhìn vào thẻ này qua tham số Principal là biết chính xác 100% ai đang gửi.
 */
public record StompPrincipal(AuthPrincipal auth) implements Principal {

    // Trả về ID người dùng (dưới dạng chuỗi) để Spring biết đường gửi tin cá nhân (convertAndSendToUser)
    @Override
    public String getName() {
        return String.valueOf(auth.userId());
    }

    public Long userId() {
        return auth.userId();
    }
}
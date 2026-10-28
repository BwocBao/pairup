package com.pairup.realtime.security;

import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * QUY TẮC: CHỈ ĐƯỢC NGHE HÒM THƯ CỦA CHÍNH MÌNH
 *
 * Cho phép App đăng ký các kênh riêng có dạng: "/user/queue/<tên_sự_kiện>" (VD: /user/queue/pong)
 *
 * Vì sao cách này an toàn tuyệt đối?
 * Khi App của ông A (ID=1) gửi yêu cầu SUBSCRIBE "/user/queue/pong", Spring sẽ nhìn vào thẻ đeo cổ
 * của ông A (StompPrincipal) và tự động ngầm chuyển đổi thành "/queue/pong-user1".
 * Kể cả ông B (ID=2) cố tình gửi y hệt "/user/queue/pong", Spring sẽ chuyển thành "/queue/pong-user2".
 * Không ai có thể nghe lén được hộp thư của ai!
 */
@Component
public class UserQueueSubscriptionRule implements SubscriptionRule {

    // Regex chặn chặt: Chỉ nhận chữ cái, số, dấu chấm, gạch ngang.
    // Ngăn chặn hacker gửi các chuỗi lạ như "/user/queue/*" (đòi nghe tất cả)
    // hay "/user/42/queue/x" (đòi nghe trộm user 42).
    private static final Pattern OWN_QUEUE = Pattern.compile("^/user/queue/[A-Za-z0-9._-]+$");

    @Override
    public boolean allows(StompPrincipal user, String destination) {
        // Trả về true (cho phép) nếu chuỗi yêu cầu khớp đúng với định dạng an toàn
        return destination != null && OWN_QUEUE.matcher(destination).matches();
    }
}
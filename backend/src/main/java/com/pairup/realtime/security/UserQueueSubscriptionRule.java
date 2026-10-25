package com.pairup.realtime.security;

import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Cho phép đăng ký các kênh RIÊNG của chính mình: "/user/queue/<tên>" (ví dụ /user/queue/pong, /user/queue/match).
 *
 * Vì sao an toàn: app đăng ký "/user/queue/x" không kèm id. Spring tự gắn nó với NGƯỜI ĐÃ XÁC THỰC của kết nối này
 * (StompPrincipal), nên người khác đăng ký cùng chuỗi đó cũng chỉ nhận tin của chính họ, không nhận được tin của mình.
 * Chỉ nhận tên đơn giản (chữ, số, dấu chấm, gạch): chặn các chuỗi lạ như "/user/queue/*" hay "/user/42/queue/x".
 */
@Component
public class UserQueueSubscriptionRule implements SubscriptionRule {

    private static final Pattern OWN_QUEUE = Pattern.compile("^/user/queue/[A-Za-z0-9._-]+$");

    @Override
    public boolean allows(StompPrincipal user, String destination) {
        return destination != null && OWN_QUEUE.matcher(destination).matches();
    }
}

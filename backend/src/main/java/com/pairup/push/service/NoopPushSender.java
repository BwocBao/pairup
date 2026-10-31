package com.pairup.push.service;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Không gửi gì, chỉ ghi log. Là mặc định (pairup.push.mode = none) để máy dev và bộ test chạy được mà không cần file khóa Firebase.
 * Khi chạy thật phải đặt PUSH_MODE=fcm (xem FirebasePushSender), nếu không cuộc gọi đến khi app tắt sẽ không đổ chuông.
 */
@Component
@ConditionalOnProperty(prefix = "pairup.push", name = "mode", havingValue = "none", matchIfMissing = true)
public class NoopPushSender implements PushSender {

    private static final Logger log = LoggerFactory.getLogger(NoopPushSender.class);

    @Override
    public List<String> send(List<String> tokens, Map<String, String> data, boolean urgent, Duration ttl, String collapseKey) {
        log.debug("Bỏ qua thông báo đẩy {} tới {} máy (pairup.push.mode=none)", data.get("type"), tokens.size());
        return List.of();
    }
}

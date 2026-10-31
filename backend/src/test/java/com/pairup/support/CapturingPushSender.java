package com.pairup.support;

import com.pairup.push.service.PushSender;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Thay cho Firebase trong test: giữ lại mọi thông báo đẩy được "gửi" để test kiểm tra, và cho phép đánh dấu một mã là "đã chết"
 * (giả lập Firebase báo UNREGISTERED) để kiểm tra việc dọn mã. pairup.push.mode=test tắt hai bộ gửi thật.
 */
public class CapturingPushSender implements PushSender {

    /** Một lần gửi: tới những mã nào, nội dung, ưu tiên cao hay không, hạn giao. */
    public record Sent(List<String> tokens, Map<String, String> data, boolean urgent, Duration ttl, String collapseKey) {
        public String type() {
            return data.get("type");
        }
    }

    private final List<Sent> sent = new CopyOnWriteArrayList<>();
    private final Set<String> dead = ConcurrentHashMap.newKeySet();

    @Override
    public List<String> send(List<String> tokens, Map<String, String> data, boolean urgent, Duration ttl, String collapseKey) {
        sent.add(new Sent(List.copyOf(tokens), Map.copyOf(data), urgent, ttl, collapseKey));
        return tokens.stream().filter(dead::contains).toList();
    }

    public List<Sent> all() {
        return List.copyOf(sent);
    }

    /** Các lần gửi loại {@code type} (CALL_INVITE, CALL_CANCEL) tới máy có mã {@code token}. */
    public List<Sent> to(String token, String type) {
        return sent.stream().filter(s -> s.tokens().contains(token) && type.equals(s.type())).toList();
    }

    public void markDead(String token) {
        dead.add(token);
    }

    public void clear() {
        sent.clear();
        dead.clear();
    }
}

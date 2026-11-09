package com.pairup.push.service;

import com.pairup.push.repository.DeviceTokenRepository;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Thông báo đẩy tới các máy của một người: quản lý mã thiết bị (app đăng ký khi mở, xóa khi đăng xuất) và gửi tin đi.
 *
 * Việc GỬI chạy ở luồng riêng (pushExecutor, xem AsyncConfig): Firebase là gọi mạng ra ngoài, có thể chậm hoặc lỗi, không được làm chậm
 * API cuộc gọi hay giữ kết nối database. Lỗi gửi chỉ ghi log, không làm hỏng việc gọi (đã lưu CSDL và đã báo qua WebSocket).
 * Hàng chờ đầy thì bỏ bớt (mất một thông báo, chứ không làm đổ cả server).
 */
@Service
public class PushService {

    private static final Logger log = LoggerFactory.getLogger(PushService.class);

    /** Mỗi người giữ tối đa bấy nhiêu mã thiết bị (mã mới nhất); chống bảng phình ra khi một người cài lại app nhiều lần. */
    private static final int MAX_TOKENS_PER_USER = 10;

    private final DeviceTokenRepository tokens;
    private final PushSender sender;
    private final Executor executor;

    public PushService(DeviceTokenRepository tokens, PushSender sender, @Qualifier("pushExecutor") Executor executor) {
        this.tokens = tokens;
        this.sender = sender;
        this.executor = executor;
    }

    /** Ghi mã FCM của máy này cho {@code userId} (gọi lặp lại vô hại; đổi tài khoản trên máy thì mã chuyển sang người mới). */
    @Transactional
    public void register(Long userId, String fcmToken) {
        tokens.upsert(userId, fcmToken.trim());
        tokens.trimTo(userId, MAX_TOKENS_PER_USER);
    }

    /** Xóa mã của máy này (đăng xuất). Mã không có hoặc của người khác thì không làm gì. */
    @Transactional
    public void unregister(Long userId, String fcmToken) {
        tokens.removeOf(userId, fcmToken.trim());
    }

    /**
     * Gửi một tin dữ liệu tới MỌI máy của {@code userId}, ở luồng riêng. Trả về ngay, không chờ Firebase.
     * Nên gọi SAU KHI giao dịch đã commit (từ @TransactionalEventListener AFTER_COMMIT), để không báo một việc mà database không có.
     */
    public void sendToUser(Long userId, Map<String, String> data, boolean urgent, Duration ttl) {
        sendToUser(userId, data, urgent, ttl, null);
    }

    /** Như trên, kèm khóa gộp: các tin cùng khóa chưa kịp giao thì chỉ giữ tin mới nhất (xem PushSender). */
    public void sendToUser(Long userId, Map<String, String> data, boolean urgent, Duration ttl, String collapseKey) {
        try {
            executor.execute(() -> deliver(userId, data, urgent, ttl, collapseKey));
        } catch (RejectedExecutionException e) {
            log.warn("Hàng chờ thông báo đẩy đầy, bỏ thông báo {} cho người dùng {}", data.get("type"), userId);
        }
    }

    /**
     * Chạy ở luồng riêng (xem sendToUser): lấy mọi mã thiết bị của người nhận, nhờ PushSender gửi, rồi xóa những mã Firebase báo đã chết
     * (app bị gỡ hoặc mã đã đổi) để lần sau không gửi vô ích. Người chưa đăng ký máy nào thì bỏ qua lặng lẽ.
     * Bắt mọi lỗi tại đây: thông báo đẩy chỉ là thêm, một lần gửi hỏng không được làm sập luồng hay ảnh hưởng việc đã lưu.
     */
    private void deliver(Long userId, Map<String, String> data, boolean urgent, Duration ttl, String collapseKey) {
        try {
            List<String> mine = tokens.tokensOf(userId);
            if (mine.isEmpty()) {
                return;
            }
            List<String> dead = sender.send(mine, data, urgent, ttl, collapseKey);
            if (!dead.isEmpty()) {
                tokens.removeAll(dead);
            }
        } catch (RuntimeException e) {
            log.warn("Gửi thông báo đẩy {} cho người dùng {} lỗi: {}", data.get("type"), userId, e.toString());
        }
    }
}

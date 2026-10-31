package com.pairup.notification.service;

import com.pairup.notification.repository.NotificationRepository;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Xóa thông báo cũ hơn pairup.notification.retention (mặc định 90 ngày), để bảng không phình mãi. Chạy định kỳ (mặc định 6 giờ một lần).
 * Thông báo cũ cỡ đó không còn ai cuộn tới; xóa theo thời gian tạo, bất kể đã đọc hay chưa. An toàn khi nhiều bản server cùng chạy
 * (hai bản cùng xóa một tập thì bản sau không còn gì để xóa).
 */
@Component
public class NotificationCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(NotificationCleanupJob.class);

    private final NotificationRepository notifications;
    private final Duration retention;

    public NotificationCleanupJob(NotificationRepository notifications,
                                  @Value("${pairup.notification.retention:P90D}") Duration retention) {
        this.notifications = notifications;
        this.retention = retention;
    }

    /**
     * Điểm vào của lịch chạy. {@code @Transactional} phải nằm Ở ĐÂY (giống AccountCleanupJob): nếu chỉ đặt ở {@link #purge()} thì lời gọi
     * {@code purge()} từ trong cùng lớp đi thẳng, không qua lớp bọc giao dịch, và câu DELETE báo "no transaction available".
     */
    @Scheduled(fixedDelayString = "${pairup.notification.cleanup-interval:PT6H}", initialDelayString = "${pairup.notification.cleanup-initial-delay:PT2M}")
    @Transactional
    public void run() {
        try {
            int removed = purge();
            if (removed > 0) {
                log.info("Dọn thông báo: xóa {} thông báo cũ hơn {} ngày", removed, retention.toDays());
            }
        } catch (RuntimeException e) {
            log.warn("Dọn thông báo lỗi (lượt sau sẽ thử lại): {}", e.toString());
        }
    }

    /** Xóa thông báo cũ hơn thời hạn giữ. Trả số dòng đã xóa. */
    @Transactional
    public int purge() {
        return notifications.deleteCreatedBefore(Instant.now().minus(retention));
    }
}

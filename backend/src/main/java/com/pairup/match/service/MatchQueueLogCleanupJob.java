package com.pairup.match.service;

import com.pairup.match.repository.MatchQueueRepository;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Xóa nhật ký hàng đợi ghép cặp (match_queue_log) cũ hơn pairup.match.queue-log-retention, để bảng không phình mãi (mỗi lượt tìm bạn một dòng).
 * Mặc định giữ 100 ngày: dài hơn mức xem tối đa của dashboard admin (90 ngày, xem AdminMetricsService.MAX_DAYS) nên số liệu trong khoảng đó luôn đủ.
 * Xóa theo lúc rời hàng đợi. Chạy định kỳ (mặc định 6 giờ một lần). An toàn khi nhiều bản server cùng chạy (bản sau không còn gì để xóa).
 * Cùng khuôn với NotificationCleanupJob.
 */
@Component
public class MatchQueueLogCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(MatchQueueLogCleanupJob.class);

    private final MatchQueueRepository queue;
    private final Duration retention;

    public MatchQueueLogCleanupJob(MatchQueueRepository queue, @Value("${pairup.match.queue-log-retention:P100D}") Duration retention) {
        this.queue = queue;
        this.retention = retention;
    }

    /** Điểm vào của lịch chạy. {@code @Transactional} phải nằm Ở ĐÂY (xem giải thích ở NotificationCleanupJob.run). */
    @Scheduled(fixedDelayString = "${pairup.match.queue-log-cleanup-interval:PT6H}", initialDelayString = "${pairup.match.queue-log-cleanup-initial-delay:PT3M}")
    @Transactional
    public void run() {
        try {
            int removed = purge();
            if (removed > 0) {
                log.info("Dọn nhật ký hàng đợi ghép cặp: xóa {} dòng cũ hơn {} ngày", removed, retention.toDays());
            }
        } catch (RuntimeException e) {
            log.warn("Dọn nhật ký hàng đợi lỗi (lượt sau sẽ thử lại): {}", e.toString());
        }
    }

    /** Xóa nhật ký rời hàng đợi cũ hơn thời hạn giữ. Trả số dòng đã xóa. */
    @Transactional
    public int purge() {
        return queue.deleteLogsLeftBefore(Instant.now().minus(retention));
    }
}

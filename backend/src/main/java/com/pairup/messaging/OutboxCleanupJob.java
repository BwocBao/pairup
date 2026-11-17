package com.pairup.messaging;

import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Xóa các dòng outbox_event đã gửi (SENT) quá pairup.outbox.retention (mặc định 7 ngày) để bảng không phình mãi. Giữ vài ngày để tra
 * "việc này đã gửi chưa, lúc nào" khi điều tra. Không đụng tới dòng PENDING. An toàn khi nhiều bản server cùng chạy.
 */
@Component
public class OutboxCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(OutboxCleanupJob.class);

    private final NamedParameterJdbcTemplate jdbc;
    private final Duration retention;

    public OutboxCleanupJob(NamedParameterJdbcTemplate jdbc, @Value("${pairup.outbox.retention:P7D}") Duration retention) {
        this.jdbc = jdbc;
        this.retention = retention;
    }

    @Scheduled(fixedDelayString = "${pairup.outbox.cleanup-interval:PT6H}", initialDelayString = "${pairup.outbox.cleanup-initial-delay:PT5M}")
    public void run() {
        try {
            int removed = purge();
            if (removed > 0) {
                log.info("Dọn hộp thư đi: xóa {} việc đã gửi quá {} ngày", removed, retention.toDays());
            }
        } catch (RuntimeException e) {
            log.warn("Dọn hộp thư đi lỗi (lượt sau sẽ thử lại): {}", e.toString());
        }
    }

    /** Xóa các dòng đã gửi quá thời hạn giữ. Trả số dòng đã xóa. */
    public int purge() {
        return jdbc.update("DELETE FROM outbox_event WHERE status = 'SENT' AND sent_at < now() - make_interval(secs => :secs)",
                new MapSqlParameterSource("secs", (double) retention.toSeconds()));
    }
}

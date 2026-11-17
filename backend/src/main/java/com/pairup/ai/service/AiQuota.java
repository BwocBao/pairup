package com.pairup.ai.service;

import com.pairup.progress.service.GoalCalendar;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Hạn mức số BUỔI luyện với gia sư AI mỗi người mỗi ngày (pairup.ai.daily-session-limit). Bộ đếm nằm trong Redis, khóa
 * {@code ai:quota:{userId}:{yyyyMMdd}} với ngày tính theo giờ Việt Nam (xem GoalCalendar) và tự hết hạn lúc 00:00 giờ Việt Nam.
 *
 * Hạn mức bảo vệ chi phí LLM: đếm theo BUỔI chứ không theo lượt nói, nên một buổi dài không tốn thêm hạn mức; chi phí thật tỉ lệ với số lượt
 * nói, cần thì đặt thêm trần số lượt mỗi buổi sau này.
 *
 * Dùng trong giao dịch bắt đầu buổi: {@link #tryConsume} cộng 1 ngay; nếu giao dịch sau đó LÙI LẠI (chủ đề không tồn tại, trùng buổi đang chạy, lỗi
 * CSDL) thì tự trả lại 1 để người dùng không mất lượt oan. Redis chết thì lỗi được ném ra (đóng cửa khi lỗi, như RateLimiter), không cho luyện không giới hạn.
 */
@Component
public class AiQuota {

    private static final Logger log = LoggerFactory.getLogger(AiQuota.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;

    private final StringRedisTemplate redis;
    private final GoalCalendar calendar;
    private final int limit;

    public AiQuota(StringRedisTemplate redis, GoalCalendar calendar, @Value("${pairup.ai.daily-session-limit:20}") int limit) {
        this.redis = redis;
        this.calendar = calendar;
        this.limit = limit;
    }

    public int limit() {
        return limit;
    }

    /** Cộng một buổi vào hôm nay. Trả false (và không tính) nếu đã hết hạn mức. */
    public boolean tryConsume(Long userId) {
        String key = keyOf(userId, calendar.today());
        Long used = redis.opsForValue().increment(key);
        // đặt hạn mỗi lần (cùng một thời điểm nên vô hại): không để lại khóa vĩnh viễn nếu server sập giữa INCR và EXPIRE
        redis.expireAt(key, endOfDay(calendar.today()));
        if (used != null && used > limit) {
            redis.opsForValue().decrement(key);
            return false;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        refund(key);
                    }
                }
            });
        }
        return true;
    }

    /** Số buổi còn lại hôm nay (không âm). */
    public int remaining(Long userId) {
        String value = redis.opsForValue().get(keyOf(userId, calendar.today()));
        int used = value == null ? 0 : Integer.parseInt(value);
        return Math.max(0, limit - used);
    }

    private void refund(String key) {
        try {
            Long left = redis.opsForValue().decrement(key);
            if (left != null && left < 0) {
                redis.opsForValue().increment(key);   // không để bộ đếm âm
            }
        } catch (RuntimeException e) {
            log.warn("Không trả lại được lượt luyện AI (Redis lỗi): {}", e.toString());
        }
    }

    private String keyOf(Long userId, LocalDate day) {
        return "ai:quota:" + userId + ":" + DAY.format(day);
    }

    private Instant endOfDay(LocalDate day) {
        return day.plusDays(1).atStartOfDay(calendar.zone()).toInstant();
    }
}

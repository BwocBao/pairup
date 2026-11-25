package com.pairup.messaging;

import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.ImmediateRequeueAmqpException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Thử lại việc nền khi gặp lỗi TẠM THỜI (LLM chập chờn, CSDL nghẽn), dùng chung cho mọi worker. Lịch nghỉ giữa các lần lấy từ pairup.messaging.retry.*,
 * số lần thử = số khoảng nghỉ + 1. Hết lần mà vẫn lỗi thì ném {@link AmqpRejectAndDontRequeueException}: bộ nhận tin KHÔNG đưa việc
 * trở lại hàng đợi mà chuyển sang hàng thư chết "{tên}.dlq" để người vận hành xem lại.
 *
 * Có HAI lịch:
 * <ul>
 *   <li>{@link #run}: việc nền (chấm điểm, sửa lỗi, bộ nhớ, chấm báo cáo). Mặc định 4 lần, nghỉ 3, 10, 20 giây: nhà cung cấp LLM quá tải (HTTP 503)
 *       thường kéo dài hàng chục giây, nghỉ ngắn quá thì bỏ cuộc trước khi nó hồi.</li>
 *   <li>{@link #runInteractive}: lời đáp hội thoại, người học đang ngồi chờ và app chỉ đợi 45 giây. Mặc định 3 lần, nghỉ 1, 2 giây.</li>
 * </ul>
 *
 * Lỗi VĨNH VIỄN (việc sai nội dung, buổi luyện không tồn tại) thì worker ném thẳng AmqpRejectAndDontRequeueException; lớp này cho đi qua,
 * không thử lại vô ích.
 *
 * Tự viết thay vì dùng cấu hình thử lại có sẵn của Spring Boot vì cấu hình đó không phân biệt được lỗi vĩnh viễn (cũng thử lại).
 * Thử lại diễn ra NGAY TRONG luồng nhận tin: với prefetch 1, hàng đợi chờ trong lúc nghỉ, và đó là điều ta muốn khi nhà cung cấp LLM đang quá tải.
 */
@Component
public class WorkRetry {

    private static final Logger log = LoggerFactory.getLogger(WorkRetry.class);

    /** Cách nghỉ giữa hai lần thử; tách ra để test ghi lại được lịch nghỉ mà không phải chờ thật. */
    interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    private final List<Duration> delays;
    private final List<Duration> interactiveDelays;
    private final Sleeper sleeper;

    @Autowired
    public WorkRetry(@Value("${pairup.messaging.retry.delays:PT3S,PT10S,PT20S}") List<Duration> delays,
                     @Value("${pairup.messaging.retry.interactive-delays:PT1S,PT2S}") List<Duration> interactiveDelays) {
        this(delays, interactiveDelays, Thread::sleep);
        log.info("Thử lại việc nền: nghỉ {}; lời đáp hội thoại: nghỉ {}", this.delays, this.interactiveDelays);
    }

    WorkRetry(List<Duration> delays, List<Duration> interactiveDelays, Sleeper sleeper) {
        this.delays = List.copyOf(delays);
        this.interactiveDelays = List.copyOf(interactiveDelays);
        this.sleeper = sleeper;
    }

    /** Chạy việc nền; lỗi tạm thời được thử lại. {@code what} chỉ để ghi log (ví dụ "ai.feedback ..."). */
    public void run(String what, Runnable task) {
        attempt(what, task, delays);
    }

    /** Như {@link #run} nhưng dùng lịch ngắn, cho việc mà người dùng đang chờ trực tiếp. */
    public void runInteractive(String what, Runnable task) {
        attempt(what, task, interactiveDelays);
    }

    private void attempt(String what, Runnable task, List<Duration> schedule) {
        int maxAttempts = schedule.size() + 1;
        for (int attempt = 1; ; attempt++) {
            try {
                task.run();
                return;
            } catch (AmqpRejectAndDontRequeueException permanent) {
                throw permanent;
            } catch (RuntimeException e) {
                if (attempt >= maxAttempts) {
                    log.warn("{}: lỗi sau {} lần thử, chuyển sang thư chết: {}", what, attempt, e.toString());
                    throw new AmqpRejectAndDontRequeueException(what + ": hết số lần thử", e);
                }
                long waitMs = schedule.get(attempt - 1).toMillis();
                log.info("{}: lỗi lần {}/{}, thử lại sau {} ms: {}", what, attempt, maxAttempts, waitMs, e.toString());
                try {
                    sleeper.sleep(waitMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    // Server đang tắt: trả việc về hàng đợi (không phải lỗi của việc), lần chạy sau làm tiếp.
                    throw new ImmediateRequeueAmqpException(what + ": bị ngắt khi đang chờ thử lại", ie);
                }
            }
        }
    }
}

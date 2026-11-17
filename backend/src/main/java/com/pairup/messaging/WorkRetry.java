package com.pairup.messaging;

import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.ImmediateRequeueAmqpException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Thử lại việc nền khi gặp lỗi TẠM THỜI (LLM chập chờn, CSDL nghẽn), dùng chung cho mọi worker. Mặc định tối đa 3 lần, nghỉ 1 giây rồi 2 giây
 * giữa các lần (pairup.messaging.retry.*). Hết lần mà vẫn lỗi thì ném {@link AmqpRejectAndDontRequeueException}: bộ nhận tin KHÔNG đưa việc
 * trở lại hàng đợi mà chuyển sang hàng thư chết "{tên}.dlq" để người vận hành xem lại.
 *
 * Lỗi VĨNH VIỄN (việc sai nội dung, buổi luyện không tồn tại) thì worker ném thẳng AmqpRejectAndDontRequeueException; lớp này cho đi qua,
 * không thử lại vô ích.
 *
 * Tự viết thay vì dùng cấu hình thử lại có sẵn của Spring Boot vì cấu hình đó không phân biệt được lỗi vĩnh viễn (cũng thử lại 3 lần).
 * Thử lại diễn ra NGAY TRONG luồng nhận tin: với prefetch 1, hàng đợi chờ trong lúc nghỉ, và đó là điều ta muốn khi nhà cung cấp LLM đang quá tải.
 */
@Component
public class WorkRetry {

    private static final Logger log = LoggerFactory.getLogger(WorkRetry.class);

    private final int maxAttempts;
    private final Duration initialBackoff;

    public WorkRetry(@Value("${pairup.messaging.retry.max-attempts:3}") int maxAttempts,
                     @Value("${pairup.messaging.retry.initial-backoff:PT1S}") Duration initialBackoff) {
        this.maxAttempts = Math.max(1, maxAttempts);
        this.initialBackoff = initialBackoff;
    }

    /** Chạy {@code task}; lỗi tạm thời được thử lại. {@code what} chỉ để ghi log (ví dụ "ai.chat session=...#3"). */
    public void run(String what, Runnable task) {
        long backoffMs = initialBackoff.toMillis();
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
                log.info("{}: lỗi lần {}/{}, thử lại sau {} ms: {}", what, attempt, maxAttempts, backoffMs, e.toString());
                try {
                    Thread.sleep(backoffMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    // Server đang tắt: trả việc về hàng đợi (không phải lỗi của việc), lần chạy sau làm tiếp.
                    throw new ImmediateRequeueAmqpException(what + ": bị ngắt khi đang chờ thử lại", ie);
                }
                backoffMs *= 2;
            }
        }
    }
}

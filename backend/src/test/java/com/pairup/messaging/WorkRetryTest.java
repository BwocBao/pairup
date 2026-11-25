package com.pairup.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;

/** Lịch thử lại: việc nền và lời đáp hội thoại dùng hai lịch khác nhau. Không chờ thật, chỉ ghi lại các khoảng nghỉ. */
class WorkRetryTest {

    private final List<Long> slept = new ArrayList<>();
    private final AtomicInteger calls = new AtomicInteger();

    private final WorkRetry retry = new WorkRetry(
            List.of(Duration.ofSeconds(3), Duration.ofSeconds(10), Duration.ofSeconds(20)),
            List.of(Duration.ofSeconds(1), Duration.ofSeconds(2)),
            slept::add);

    private Runnable failing(int times) {
        return () -> {
            if (calls.incrementAndGet() <= times) {
                throw new IllegalStateException("quá tải");
            }
        };
    }

    @Test
    @DisplayName("Việc nền: 4 lần thử, nghỉ 3, 10, 20 giây rồi vào thư chết")
    void backgroundSchedule() {
        assertThatThrownBy(() -> retry.run("ai.feedback x", failing(99))).isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThat(calls.get()).isEqualTo(4);
        assertThat(slept).containsExactly(3000L, 10000L, 20000L);
    }

    @Test
    @DisplayName("Lời đáp hội thoại: 3 lần thử, nghỉ 1, 2 giây")
    void interactiveSchedule() {
        assertThatThrownBy(() -> retry.runInteractive("ai.chat x", failing(99))).isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThat(calls.get()).isEqualTo(3);
        assertThat(slept).containsExactly(1000L, 2000L);
    }

    @Test
    @DisplayName("Lần thử thứ tư thành công thì không vào thư chết")
    void succeedsOnLastAttempt() {
        retry.run("ai.feedback x", failing(3));
        assertThat(calls.get()).isEqualTo(4);
        assertThat(slept).hasSize(3);
    }

    @Test
    @DisplayName("Lỗi vĩnh viễn: không thử lại, không nghỉ")
    void permanentFailure() {
        assertThatThrownBy(() -> retry.run("ai.feedback x", () -> {
            calls.incrementAndGet();
            throw new AmqpRejectAndDontRequeueException("việc sai nội dung");
        })).isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThat(calls.get()).isEqualTo(1);
        assertThat(slept).isEmpty();
    }
}

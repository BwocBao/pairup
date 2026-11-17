package com.pairup.ai.llm.gemini;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pairup.ai.llm.gemini.GeminiException.Kind;
import com.pairup.ai.llm.gemini.GeminiLlmClientTest.MemoryCounter;
import com.pairup.ai.llm.gemini.GeminiLlmClientTest.MutableClock;
import com.pairup.ai.llm.gemini.GeminiRateLimiter.Priority;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bộ giới hạn tốc độ: không bao giờ vượt số lượt mỗi phút và mỗi ngày của từng mô hình, ưu tiên việc đáp lời hơn kiểm lỗi, ngày tính theo giờ Thái Bình Dương.
 */
class GeminiRateLimiterTest {

    private static GeminiSettings settings(int rpm, int reserve, Duration window, int dailyBudget) {
        return GeminiSettings.defaults("http://unused", "k").withRpm(rpm, reserve, window).withDailyBudget(dailyBudget);
    }

    private static GeminiRateLimiter limiter(GeminiSettings s, MemoryCounter counter, Clock clock) {
        return new GeminiRateLimiter(s, counter, clock);
    }

    private static GeminiRateLimiter realTime(int rpm, int reserve, Duration window) {
        return limiter(settings(rpm, reserve, window, 1000), new MemoryCounter(), Clock.systemUTC());
    }

    private static void kind(Runnable r, Kind expected) {
        assertThatThrownBy(r::run).isInstanceOf(GeminiException.class).satisfies(e -> assertThat(((GeminiException) e).kind()).isEqualTo(expected));
    }

    // ------------------------------------------------------------------ mỗi phút

    @Test
    void callsUpToTheLimitPassImmediatelyAndTheNextOneIsRefused() {
        GeminiRateLimiter l = realTime(3, 0, Duration.ofSeconds(30));
        for (int i = 0; i < 3; i++) {
            l.acquire("m", Priority.HIGH, Duration.ZERO);
        }

        kind(() -> l.acquire("m", Priority.HIGH, Duration.ofMillis(50)), Kind.RATE_LIMITED);
    }

    @Test
    void aCallWaitsUntilTheWindowSlidesWhenItIsAllowedToWait() {
        GeminiRateLimiter l = realTime(2, 0, Duration.ofMillis(500));
        l.acquire("m", Priority.HIGH, Duration.ZERO);
        l.acquire("m", Priority.HIGH, Duration.ZERO);

        long start = System.currentTimeMillis();
        l.acquire("m", Priority.HIGH, Duration.ofSeconds(3));

        assertThat(System.currentTimeMillis() - start).as("phải chờ cửa sổ trượt").isGreaterThanOrEqualTo(350);
    }

    @Test
    void eachModelHasItsOwnWindow() {
        GeminiRateLimiter l = realTime(1, 0, Duration.ofSeconds(30));
        l.acquire("model-a", Priority.HIGH, Duration.ZERO);

        l.acquire("model-b", Priority.HIGH, Duration.ZERO);
        kind(() -> l.acquire("model-a", Priority.HIGH, Duration.ZERO), Kind.RATE_LIMITED);
    }

    @Test
    @DisplayName("Ưu tiên: kiểm lỗi (LOW) không được dùng phần dành riêng, đáp lời (HIGH) vẫn dùng đủ rpm")
    void lowPriorityCannotUseTheReservedSlots() {
        GeminiRateLimiter l = realTime(4, 2, Duration.ofSeconds(30));
        l.acquire("m", Priority.LOW, Duration.ZERO);
        l.acquire("m", Priority.LOW, Duration.ZERO);

        kind(() -> l.acquire("m", Priority.LOW, Duration.ZERO), Kind.RATE_LIMITED);
        l.acquire("m", Priority.HIGH, Duration.ZERO);
        l.acquire("m", Priority.HIGH, Duration.ZERO);
        kind(() -> l.acquire("m", Priority.HIGH, Duration.ZERO), Kind.RATE_LIMITED);
    }

    @Test
    void theReserveNeverStarvesLowPriorityCompletely() {
        GeminiRateLimiter l = realTime(2, 5, Duration.ofSeconds(30));       // dự phòng lớn hơn rpm: vẫn cho ít nhất một lượt

        l.acquire("m", Priority.LOW, Duration.ZERO);
        kind(() -> l.acquire("m", Priority.LOW, Duration.ZERO), Kind.RATE_LIMITED);
    }

    @Test
    @DisplayName("Nhiều luồng tranh nhau: trong mọi cửa sổ không bao giờ quá rpm lượt")
    void concurrentCallersNeverExceedTheLimitInAnyWindow() throws Exception {
        long windowMs = 600;
        GeminiRateLimiter l = realTime(3, 0, Duration.ofMillis(windowMs));
        int callers = 9;
        List<Long> times = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(callers);
        try {
            for (int i = 0; i < callers; i++) {
                pool.submit(() -> {
                    go.await();
                    l.acquire("m", Priority.HIGH, Duration.ofSeconds(10));
                    times.add(System.currentTimeMillis());
                    return null;
                });
            }
            go.countDown();
            pool.shutdown();
            assertThat(pool.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        } finally {
            pool.shutdownNow();
        }

        List<Long> sorted = new ArrayList<>(times);
        Collections.sort(sorted);
        assertThat(sorted).hasSize(callers);
        for (int i = 3; i < sorted.size(); i++) {
            assertThat(sorted.get(i) - sorted.get(i - 3)).as("lượt thứ %d phải cách lượt thứ %d ít nhất một cửa sổ", i, i - 3).isGreaterThanOrEqualTo(windowMs - 80);
        }
    }

    // ------------------------------------------------------------------ mỗi ngày

    @Test
    @DisplayName("Ngân sách ngày: vượt thì từ chối, trả lại lượt đã đếm, khóa mô hình; sang ngày Thái Bình Dương mới thì dùng lại")
    void dailyBudgetStopsTheModelUntilTheNextPacificDay() {
        MemoryCounter counter = new MemoryCounter();
        MutableClock clock = new MutableClock(Instant.parse("2026-11-18T12:00:00Z"));
        GeminiRateLimiter l = limiter(settings(100, 0, Duration.ofSeconds(60), 3), counter, clock);
        for (int i = 0; i < 3; i++) {
            l.acquire("m", Priority.HIGH, Duration.ZERO);
        }

        kind(() -> l.acquire("m", Priority.HIGH, Duration.ZERO), Kind.DAILY_EXHAUSTED);
        assertThat(counter.counts.get("m@2026-11-18").get()).as("lượt bị từ chối được trả lại").isEqualTo(3);
        assertThat(l.isDailyExhausted("m")).isTrue();
        kind(() -> l.acquire("m", Priority.HIGH, Duration.ZERO), Kind.DAILY_EXHAUSTED);
        assertThat(counter.counts.get("m@2026-11-18").get()).as("lượt bị khóa không đếm thêm").isEqualTo(3);

        clock.advance(Duration.ofHours(21));                       // 09:00 UTC ngày 19 = 01:00 giờ Thái Bình Dương ngày 19
        l.acquire("m", Priority.HIGH, Duration.ZERO);
        assertThat(l.isDailyExhausted("m")).isFalse();
        assertThat(counter.counts.get("m@2026-11-19").get()).isEqualTo(1);
    }

    @Test
    void theDayIsCountedInPacificTimeNotUtc() {
        MemoryCounter counter = new MemoryCounter();
        MutableClock clock = new MutableClock(Instant.parse("2026-11-18T07:30:00Z"));      // 23:30 ngày 17 giờ Thái Bình Dương
        GeminiRateLimiter l = limiter(settings(100, 0, Duration.ofSeconds(60), 100), counter, clock);

        l.acquire("m", Priority.HIGH, Duration.ZERO);
        clock.advance(Duration.ofHours(1));                                               // 00:30 ngày 18 giờ Thái Bình Dương
        l.acquire("m", Priority.HIGH, Duration.ZERO);

        assertThat(counter.counts.get("m@2026-11-17").get()).isEqualTo(1);
        assertThat(counter.counts.get("m@2026-11-18").get()).isEqualTo(1);
    }

    @Test
    void theDailyBudgetIsPerModel() {
        MemoryCounter counter = new MemoryCounter();
        GeminiRateLimiter l = limiter(settings(100, 0, Duration.ofSeconds(60), 1), counter, Clock.systemUTC());
        l.acquire("model-a", Priority.HIGH, Duration.ZERO);

        l.acquire("model-b", Priority.HIGH, Duration.ZERO);
        kind(() -> l.acquire("model-a", Priority.HIGH, Duration.ZERO), Kind.DAILY_EXHAUSTED);
        assertThat(l.isDailyExhausted("model-b")).isFalse();
    }

    @Test
    void markingAModelExhaustedBlocksItWithoutCountingAnything() {
        MemoryCounter counter = new MemoryCounter();
        GeminiRateLimiter l = limiter(settings(100, 0, Duration.ofSeconds(60), 100), counter, Clock.systemUTC());

        l.markDailyExhausted("m");

        kind(() -> l.acquire("m", Priority.HIGH, Duration.ZERO), Kind.DAILY_EXHAUSTED);
        assertThat(counter.counts).isEmpty();
    }

    @Test
    void eachModelHasItsOwnDailyCounter() {
        MemoryCounter counter = new MemoryCounter();
        GeminiRateLimiter l = limiter(settings(100, 0, Duration.ofSeconds(60), 2), counter, Clock.systemUTC());

        l.acquire("model-a", Priority.HIGH, Duration.ZERO);
        l.acquire("model-b", Priority.HIGH, Duration.ZERO);

        assertThat(counter.counts.values()).extracting(java.util.concurrent.atomic.AtomicLong::get).containsExactlyInAnyOrder(1L, 1L);
    }
}

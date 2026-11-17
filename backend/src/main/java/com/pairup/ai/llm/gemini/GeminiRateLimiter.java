package com.pairup.ai.llm.gemini;

import com.pairup.ai.llm.gemini.GeminiException.Kind;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Giữ cho ta KHÔNG BAO GIỜ chạm hạn mức của Google (gói miễn phí: 15 lượt/phút, 500 lượt/ngày mỗi mô hình), thay vì để Google trả 429 rồi mới xử lý.
 *
 * <b>Mỗi phút:</b> cửa sổ trượt {@code rateWindow} (60 giây) đếm số lượt đã gọi từng MÔ HÌNH; đủ {@code rpm} thì người gọi CHỜ tới khi cửa sổ trượt (tối đa {@code maxWait}),
 * quá hạn chờ thì ném RATE_LIMITED để lớp trên đổi sang mô hình dự phòng. <b>Ưu tiên:</b> việc ưu tiên thấp (kiểm lỗi) chỉ được dùng {@code rpm - lowPriorityReserve} lượt,
 * phần còn lại dành cho việc ưu tiên cao (gia sư đáp lời, nhận xét cuối buổi), nên người đang nói không bị kiểm lỗi của người khác chen mất lượt.
 *
 * <b>Mỗi ngày:</b> mỗi lượt gọi được đếm qua {@link DailyCallCounter} theo ngày Thái Bình Dương (Google đặt lại hạn mức lúc nửa đêm giờ đó); vượt {@code dailyBudget}
 * thì ném DAILY_EXHAUSTED. Khi Google tự báo hết hạn mức ngày (429), {@link #markDailyExhausted} khóa mô hình đó tới nửa đêm Thái Bình Dương, các lượt sau bỏ qua ngay không gọi mạng.
 *
 * Cửa sổ nằm trong bộ nhớ của MỘT bản server (đủ khi chạy một bản; nhiều bản thì mỗi bản đặt rpm nhỏ hơn). Bộ đếm ngày thì dùng chung qua Redis.
 */
public class GeminiRateLimiter {

    /** Mức ưu tiên: HIGH dùng được toàn bộ rpm, LOW chỉ dùng phần không dành riêng. */
    public enum Priority { HIGH, LOW }

    static final ZoneId GOOGLE_ZONE = ZoneId.of("America/Los_Angeles");

    private final GeminiSettings settings;
    private final DailyCallCounter counter;
    private final Clock clock;
    private final Map<String, Deque<Long>> windows = new ConcurrentHashMap<>();
    private final Map<String, Instant> exhaustedUntil = new ConcurrentHashMap<>();

    public GeminiRateLimiter(GeminiSettings settings, DailyCallCounter counter, Clock clock) {
        this.settings = settings;
        this.counter = counter;
        this.clock = clock;
    }

    /**
     * Xin một lượt gọi cho {@code model}. Trả về khi được phép gọi ngay; ném {@link GeminiException} RATE_LIMITED (chờ quá {@code maxWait}) hoặc DAILY_EXHAUSTED.
     */
    public void acquire(String model, Priority priority, Duration maxWait) {
        Instant blockedUntil = exhaustedUntil.get(model);
        if (blockedUntil != null) {
            if (clock.instant().isBefore(blockedUntil)) {
                throw new GeminiException(Kind.DAILY_EXHAUSTED, 429, "Mô hình " + model + " đã hết hạn mức ngày, thử lại sau nửa đêm giờ Thái Bình Dương");
            }
            exhaustedUntil.remove(model);
        }
        int cap = priority == Priority.HIGH ? settings.rpm() : Math.max(1, settings.rpm() - settings.lowPriorityReserve());
        long windowMillis = settings.rateWindow().toMillis();
        long deadline = clock.millis() + maxWait.toMillis();
        Deque<Long> window = windows.computeIfAbsent(model, k -> new ArrayDeque<>());
        while (true) {
            long wait;
            synchronized (window) {
                long now = clock.millis();
                while (!window.isEmpty() && now - window.peekFirst() >= windowMillis) {
                    window.pollFirst();
                }
                if (window.size() < cap) {
                    window.addLast(now);
                    break;
                }
                wait = window.peekFirst() + windowMillis - now;
            }
            if (clock.millis() + wait > deadline) {
                throw new GeminiException(Kind.RATE_LIMITED, 429, "Đã đủ " + cap + " lượt gọi " + model + " trong " + settings.rateWindow().toSeconds() + " giây");
            }
            try {
                Thread.sleep(Math.max(10, wait));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new GeminiException(Kind.NETWORK, 0, "Bị ngắt khi chờ tới lượt gọi " + model, e);
            }
        }
        reserveDaily(model);
    }

    private void reserveDaily(String model) {
        LocalDate day = today();
        long used = counter.increment(model, day);
        if (used > settings.dailyBudget()) {
            counter.decrement(model, day);
            markDailyExhausted(model);
            throw new GeminiException(Kind.DAILY_EXHAUSTED, 429, "Đã dùng hết ngân sách " + settings.dailyBudget() + " lượt gọi " + model + " hôm nay");
        }
    }

    /** Khóa {@code model} tới nửa đêm (giờ Thái Bình Dương): gọi khi Google trả 429 vì hết hạn mức NGÀY, hoặc khi ngân sách ngày của ta đã hết. */
    public void markDailyExhausted(String model) {
        exhaustedUntil.put(model, today().plusDays(1).atStartOfDay(GOOGLE_ZONE).toInstant());
    }

    /** Ngày hiện tại theo giờ Thái Bình Dương (mốc đặt lại hạn mức của Google). */
    LocalDate today() {
        return LocalDate.now(clock.withZone(GOOGLE_ZONE));
    }

    /** Mô hình có đang bị khóa vì hết hạn mức ngày không (để test và để lớp trên bỏ qua ngay). */
    public boolean isDailyExhausted(String model) {
        Instant until = exhaustedUntil.get(model);
        return until != null && clock.instant().isBefore(until);
    }
}

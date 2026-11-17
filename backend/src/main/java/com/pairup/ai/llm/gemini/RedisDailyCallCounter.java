package com.pairup.ai.llm.gemini;

import java.time.Duration;
import java.time.LocalDate;
import org.springframework.data.redis.core.StringRedisTemplate;

/** Đếm số lượt gọi mỗi ngày bằng Redis: khóa {@code ai:llm:calls:<mô hình>:<ngày>}, tự hết hạn sau 2 ngày. */
public class RedisDailyCallCounter implements DailyCallCounter {

    private final StringRedisTemplate redis;

    public RedisDailyCallCounter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    private static String key(String model, LocalDate day) {
        return "ai:llm:calls:" + model + ":" + day;
    }

    @Override
    public long increment(String model, LocalDate day) {
        String key = key(model, day);
        Long n = redis.opsForValue().increment(key);
        if (n != null && n == 1L) {
            redis.expire(key, Duration.ofDays(2));
        }
        return n == null ? 0 : n;
    }

    @Override
    public void decrement(String model, LocalDate day) {
        redis.opsForValue().decrement(key(model, day));
    }
}

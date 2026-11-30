package com.example.pairup.progress;

import androidx.annotation.Nullable;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;

/** Phần tính toán thuần của thẻ lên trình độ (không đụng màn hình nên kiểm thử được trên máy tính). */
public final class LevelDisplay {

    private LevelDisplay() {
    }

    /** Thanh riêng của một điều kiện: đã có / cần, giới hạn 0 đến 100. */
    public static int percentOf(int current, int required) {
        if (required <= 0) {
            return 100;
        }
        return (int) Math.max(0, Math.min(100, current * 100L / required));
    }

    /** Ngày (theo giờ máy) bắt đầu được nâng nếu CÒN đang chờ; null nếu đã qua mốc hoặc không đọc được. */
    @Nullable
    public static LocalDate waitingUntil(@Nullable String nextEligibleAt, Instant now, ZoneId zone) {
        if (nextEligibleAt == null) {
            return null;
        }
        try {
            Instant eligible = Instant.parse(nextEligibleAt);
            return eligible.isAfter(now) ? eligible.atZone(zone).toLocalDate() : null;
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}

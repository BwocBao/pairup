package com.example.pairup.core;

import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;

/**
 * Đổi thời điểm ISO-8601 của server (ví dụ {@code 2026-11-01T09:30:00Z}) thành câu ngắn kiểu "2 giờ trước" cho màn Thiết bị đăng nhập.
 * Thuần Java, không phụ thuộc Android nên test được trên JVM.
 */
public final class RelativeTime {

    private RelativeTime() {
    }

    /** "Vừa xong", "15 phút trước", "2 giờ trước", "3 ngày trước"...; chuỗi rỗng nếu không đọc được thời điểm. */
    public static String format(String iso, Instant now) {
        if (iso == null || iso.isEmpty()) {
            return "";
        }
        Instant then;
        try {
            then = Instant.parse(iso);
        } catch (DateTimeParseException e) {
            return "";
        }
        return format(Duration.between(then, now));
    }

    /** Khoảng thời gian đã trôi qua; âm (đồng hồ máy lệch so với server) coi như vừa xong. */
    static String format(Duration elapsed) {
        long minutes = elapsed.toMinutes();
        if (minutes < 1) {
            return "Vừa xong";
        }
        if (minutes < 60) {
            return minutes + " phút trước";
        }
        long hours = elapsed.toHours();
        if (hours < 24) {
            return hours + " giờ trước";
        }
        long days = elapsed.toDays();
        if (days < 7) {
            return days + " ngày trước";
        }
        if (days < 30) {
            return (days / 7) + " tuần trước";
        }
        if (days < 365) {
            return (days / 30) + " tháng trước";
        }
        return (days / 365) + " năm trước";
    }
}

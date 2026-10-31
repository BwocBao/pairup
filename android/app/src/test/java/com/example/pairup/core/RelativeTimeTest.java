package com.example.pairup.core;

import static org.junit.Assert.assertEquals;

import java.time.Instant;
import org.junit.Test;

/** "2 giờ trước" cho màn Thiết bị đăng nhập. */
public class RelativeTimeTest {

    private static final Instant NOW = Instant.parse("2026-11-01T12:00:00Z");

    @Test
    public void underOneMinuteIsJustNow() {
        assertEquals("Vừa xong", RelativeTime.format("2026-11-01T11:59:30Z", NOW));
        assertEquals("Vừa xong", RelativeTime.format("2026-11-01T12:00:00Z", NOW));
    }

    @Test
    public void futureTimeFromClockSkewIsJustNow() {
        assertEquals("Vừa xong", RelativeTime.format("2026-11-01T12:05:00Z", NOW));
    }

    @Test
    public void minutesHoursDays() {
        assertEquals("1 phút trước", RelativeTime.format("2026-11-01T11:59:00Z", NOW));
        assertEquals("15 phút trước", RelativeTime.format("2026-11-01T11:45:00Z", NOW));
        assertEquals("59 phút trước", RelativeTime.format("2026-11-01T11:01:00Z", NOW));
        assertEquals("1 giờ trước", RelativeTime.format("2026-11-01T11:00:00Z", NOW));
        assertEquals("23 giờ trước", RelativeTime.format("2026-10-31T13:00:00Z", NOW));
        assertEquals("1 ngày trước", RelativeTime.format("2026-10-31T12:00:00Z", NOW));
        assertEquals("6 ngày trước", RelativeTime.format("2026-10-26T12:00:00Z", NOW));
    }

    @Test
    public void weeksMonthsYears() {
        assertEquals("1 tuần trước", RelativeTime.format("2026-10-25T12:00:00Z", NOW));
        assertEquals("3 tuần trước", RelativeTime.format("2026-10-11T12:00:00Z", NOW));
        assertEquals("1 tháng trước", RelativeTime.format("2026-10-01T12:00:00Z", NOW));
        assertEquals("5 tháng trước", RelativeTime.format("2026-06-01T12:00:00Z", NOW));
        assertEquals("1 năm trước", RelativeTime.format("2025-11-01T12:00:00Z", NOW));
    }

    @Test
    public void unreadableInputGivesEmptyString() {
        assertEquals("", RelativeTime.format(null, NOW));
        assertEquals("", RelativeTime.format("", NOW));
        assertEquals("", RelativeTime.format("hôm qua", NOW));
    }

    @Test
    public void acceptsFractionalSecondsFromServer() {
        assertEquals("2 giờ trước", RelativeTime.format("2026-11-01T09:59:59.123456Z", NOW));
    }
}

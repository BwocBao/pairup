package com.example.pairup.notifications;

import static org.junit.Assert.assertEquals;

import com.example.pairup.R;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.Test;

/** Thông báo chia nhóm theo NGÀY CỦA MÁY: hôm nay, hôm qua, cũ hơn. */
public class NotificationSectionTest {

    private static final ZoneId ZONE = ZoneId.systemDefault();
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 1);

    private static Instant at(LocalDate day, int hour) {
        return day.atTime(hour, 30).atZone(ZONE).toInstant();
    }

    @Test
    public void sameDayIsToday() {
        assertEquals(R.string.notification_section_today, NotificationsViewModel.sectionOf(at(TODAY, 0), TODAY));
        assertEquals(R.string.notification_section_today, NotificationsViewModel.sectionOf(at(TODAY, 23), TODAY));
    }

    @Test
    public void previousDayIsYesterday() {
        assertEquals(R.string.notification_section_yesterday, NotificationsViewModel.sectionOf(at(TODAY.minusDays(1), 23), TODAY));
        assertEquals(R.string.notification_section_yesterday, NotificationsViewModel.sectionOf(at(TODAY.minusDays(1), 0), TODAY));
    }

    @Test
    public void earlierIsOlder() {
        assertEquals(R.string.notification_section_older, NotificationsViewModel.sectionOf(at(TODAY.minusDays(2), 12), TODAY));
        assertEquals(R.string.notification_section_older, NotificationsViewModel.sectionOf(at(TODAY.minusMonths(3), 12), TODAY));
    }

    @Test
    public void unreadableTimeFallsToOlder() {
        assertEquals(R.string.notification_section_older, NotificationsViewModel.sectionOf(null, TODAY));
    }
}

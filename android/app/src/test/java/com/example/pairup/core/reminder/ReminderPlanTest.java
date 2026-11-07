package com.example.pairup.core.reminder;

import static org.junit.Assert.assertEquals;

import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.Test;

/** Mốc giờ của nhắc hàng ngày và nhắc lịch hẹn: đúng thứ, đúng giờ, không bao giờ trả mốc đã qua. */
public class ReminderPlanTest {

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    private static long at(int month, int day, int hour, int minute) {
        return LocalDateTime.of(2026, month, day, hour, minute).atZone(VN).toInstant().toEpochMilli();
    }

    /** 2026-11-07 là thứ bảy. */
    @Test
    public void dailyFiresTodayWhenTheTimeHasNotPassed() {
        assertEquals(at(11, 7, 20, 0), ReminderPlan.nextDailyMillis(at(11, 7, 19, 0), VN, 20, 0, ReminderPlan.ALL_DAYS));
    }

    @Test
    public void dailyMovesToTomorrowWhenTheTimeHasPassedOrIsExactlyNow() {
        assertEquals(at(11, 8, 20, 0), ReminderPlan.nextDailyMillis(at(11, 7, 21, 0), VN, 20, 0, ReminderPlan.ALL_DAYS));
        // vừa nổ đúng 20:00: lần kế tiếp là ngày mai, không đặt lại chính nó
        assertEquals(at(11, 8, 20, 0), ReminderPlan.nextDailyMillis(at(11, 7, 20, 0), VN, 20, 0, ReminderPlan.ALL_DAYS));
    }

    @Test
    public void dailyOnlyUsesTheSelectedWeekdays() {
        int monday = 1;                                  // bit0 = Thứ 2
        assertEquals(at(11, 9, 20, 0), ReminderPlan.nextDailyMillis(at(11, 7, 9, 0), VN, 20, 0, monday));   // thứ bảy -> thứ hai 09/11
        int saturdayAndSunday = (1 << 5) | (1 << 6);
        assertEquals(at(11, 7, 20, 0), ReminderPlan.nextDailyMillis(at(11, 7, 9, 0), VN, 20, 0, saturdayAndSunday));
        assertEquals(at(11, 8, 20, 0), ReminderPlan.nextDailyMillis(at(11, 7, 21, 0), VN, 20, 0, saturdayAndSunday));
    }

    @Test
    public void dailyWithOnlyTodayAndTheTimePassedWaitsAWholeWeek() {
        int saturday = 1 << 5;
        assertEquals(at(11, 14, 20, 0), ReminderPlan.nextDailyMillis(at(11, 7, 21, 0), VN, 20, 0, saturday));
    }

    @Test
    public void dailyWithNoDayReturnsMinusOne() {
        assertEquals(-1, ReminderPlan.nextDailyMillis(at(11, 7, 9, 0), VN, 20, 0, 0));
    }

    @Test
    public void dailyRollsOverTheMonthEnd() {
        // 2026-11-30 là thứ hai; 20:00 đã qua, chỉ chọn thứ hai -> thứ hai tuần sau là 07/12
        assertEquals(at(12, 7, 20, 0), ReminderPlan.nextDailyMillis(at(11, 30, 21, 0), VN, 20, 0, 1));
    }

    @Test
    public void appointmentIsRemindedTenMinutesBefore() {
        long now = at(11, 7, 12, 0);
        long appointment = at(11, 7, 20, 0);
        assertEquals(at(11, 7, 19, 50), ReminderPlan.appointmentMillis(appointment, now, true));
    }

    @Test
    public void appointmentTooCloseIsRemindedAlmostImmediately() {
        long now = at(11, 7, 19, 55);
        long appointment = at(11, 7, 20, 0);            // chỉ còn 5 phút: mốc 19:50 đã qua
        assertEquals(now + 1_000L, ReminderPlan.appointmentMillis(appointment, now, true));
    }

    @Test
    public void appointmentWithoutReminderOrInThePastHasNoTrigger() {
        long now = at(11, 7, 12, 0);
        assertEquals(-1, ReminderPlan.appointmentMillis(at(11, 7, 20, 0), now, false));
        assertEquals(-1, ReminderPlan.appointmentMillis(at(11, 7, 11, 0), now, true));
        assertEquals(-1, ReminderPlan.appointmentMillis(now, now, true));
    }

    @Test
    public void minutesLeftRoundsUpAndNeverGoesNegative() {
        long appointment = at(11, 7, 20, 0);
        assertEquals(10, ReminderPlan.minutesLeft(appointment, appointment - 10 * 60_000L));
        assertEquals(10, ReminderPlan.minutesLeft(appointment, appointment - 9 * 60_000L - 1_000L));   // còn 9 phút 59 giây
        assertEquals(1, ReminderPlan.minutesLeft(appointment, appointment - 1_000L));
        assertEquals(0, ReminderPlan.minutesLeft(appointment, appointment));
        assertEquals(0, ReminderPlan.minutesLeft(appointment, appointment + 60_000L));
    }
}

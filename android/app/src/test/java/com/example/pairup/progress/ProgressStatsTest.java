package com.example.pairup.progress;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.pairup.network.ApiModels.ProgressDay;
import com.example.pairup.progress.ProgressStats.Bar;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/** Số liệu màn Tiến bộ: làm tròn phút, so sánh với tuần trước, nhãn thứ, gộp theo tuần. */
public class ProgressStatsTest {

    private static ProgressDay day(String date, int aiSeconds, int humanSeconds, boolean reached) {
        ProgressDay d = new ProgressDay();
        d.date = date;
        d.secondsAi = aiSeconds;
        d.secondsHuman = humanSeconds;
        d.goalReached = reached;
        return d;
    }

    /** {@code n} ngày liên tiếp kết thúc ở {@code last}, mỗi ngày {@code seconds} giây nói với người. */
    private static List<ProgressDay> days(String last, int n, int seconds) {
        LocalDate end = LocalDate.parse(last);
        List<ProgressDay> out = new ArrayList<>();
        for (int i = n - 1; i >= 0; i--) {
            out.add(day(end.minusDays(i).toString(), 0, seconds, false));
        }
        return out;
    }

    @Test
    public void minutesRoundDownLikeTheServer() {
        assertEquals(0, ProgressStats.minutesOf(59));
        assertEquals(1, ProgressStats.minutesOf(60));
        assertEquals(1, ProgressStats.minutesOf(119));
        assertEquals(2, ProgressStats.minutesOf(120));
        assertEquals(85, ProgressStats.minutesOf(5100));
        // 590 giây: mục tiêu 10 phút CHƯA đạt nên không được hiện "10'"
        assertEquals(9, ProgressStats.minutesOf(590));
    }

    @Test
    public void aiAndHumanSecondsBothCount() {
        assertEquals(500, ProgressStats.seconds(day("2026-11-07", 200, 300, false)));
    }

    @Test
    public void weekChangeComparesLastSevenWithThePrevious() {
        List<ProgressDay> chart = days("2026-11-07", 14, 600);       // mỗi tuần 7 x 10 phút
        for (int i = 7; i < 14; i++) {
            chart.get(i).secondsHuman = 672;                         // tuần này 7 x 672 s = 4704 s, tuần trước 4200 s
        }

        assertEquals(Integer.valueOf(12), ProgressStats.weekChangePercent(chart));
    }

    @Test
    public void weekChangeCanBeNegative() {
        List<ProgressDay> chart = days("2026-11-07", 14, 600);
        for (int i = 7; i < 14; i++) {
            chart.get(i).secondsHuman = 300;
        }

        assertEquals(Integer.valueOf(-50), ProgressStats.weekChangePercent(chart));
    }

    @Test
    public void weekChangeIsNullWhenNotComparable() {
        assertNull("chưa đủ 14 ngày", ProgressStats.weekChangePercent(days("2026-11-07", 13, 600)));
        List<ProgressDay> noPrevious = days("2026-11-07", 14, 0);
        for (int i = 7; i < 14; i++) {
            noPrevious.get(i).secondsHuman = 600;
        }
        assertNull("tuần trước không nói phút nào: không chia cho 0", ProgressStats.weekChangePercent(noPrevious));
    }

    @Test
    public void daysReachedCountsOnlyTheLastN() {
        List<ProgressDay> chart = days("2026-11-07", 10, 600);
        chart.get(0).goalReached = true;      // ngoài 7 ngày cuối
        chart.get(4).goalReached = true;
        chart.get(9).goalReached = true;

        assertEquals(2, ProgressStats.daysReached(chart, 7));
        assertEquals(3, ProgressStats.daysReached(chart, 30));
    }

    @Test
    public void dailyBarsLabelWeekdaysAndHighlightToday() {
        // 2026-11-07 là thứ bảy, nên 7 ngày cuối đi từ chủ nhật 01/11 tới thứ bảy 07/11
        List<Bar> bars = ProgressStats.dailyBars(days("2026-11-07", 14, 600), 7);

        assertEquals(7, bars.size());
        assertEquals("CN", bars.get(0).label);
        assertEquals("T2", bars.get(1).label);
        assertEquals("T3", bars.get(2).label);
        assertEquals("T7", bars.get(6).label);
        assertTrue("ngày cuối là hôm nay, được tô viền", bars.get(6).highlight);
        assertEquals(10, bars.get(0).minutes);
        for (int i = 0; i < 6; i++) {
            assertEquals(false, bars.get(i).highlight);
        }
    }

    @Test
    public void dailyBarsWithShortChartAreNotPadded() {
        assertEquals(3, ProgressStats.dailyBars(days("2026-11-07", 3, 60), 7).size());
        assertEquals(0, ProgressStats.dailyBars(new ArrayList<>(), 7).size());
    }

    @Test
    public void weeklyBarsGroupFromTheEndBackwards() {
        List<Bar> bars = ProgressStats.weeklyBars(days("2026-11-07", 17, 600));   // 7 + 7 + 3

        assertEquals(3, bars.size());
        assertEquals("nhóm cuối: 7 ngày gần nhất", 70, bars.get(2).minutes);
        assertEquals("nhóm đầu ngắn hơn 7 ngày", 30, bars.get(0).minutes);
        assertEquals("nhãn là ngày đầu nhóm: 2026-11-01", "01/11", bars.get(2).label);
        assertEquals("nhãn nhóm đầu là ngày đầu tiên của biểu đồ", "22/10", bars.get(0).label);
        assertTrue(bars.get(2).highlight);
    }

    @Test
    public void weeklyBarGoalReachedNeedsEveryDay() {
        List<ProgressDay> chart = days("2026-11-07", 7, 600);
        for (ProgressDay d : chart) {
            d.goalReached = true;
        }
        assertTrue(ProgressStats.weeklyBars(chart).get(0).goalReached);

        chart.get(3).goalReached = false;
        assertEquals(false, ProgressStats.weeklyBars(chart).get(0).goalReached);
    }

    @Test
    public void badDatesDoNotCrash() {
        assertEquals("-", ProgressStats.weekdayLabel(null));
        assertEquals("-", ProgressStats.weekdayLabel("hôm qua"));
        assertEquals("-", ProgressStats.shortDate("2026/11/07"));
        assertEquals("07/11", ProgressStats.shortDate("2026-11-07"));
    }

    @Test
    public void maxMinutesIsNeverZero() {
        assertEquals(1, ProgressStats.maxMinutes(new ArrayList<>(), 0));
        assertEquals(10, ProgressStats.maxMinutes(ProgressStats.dailyBars(days("2026-11-07", 3, 60), 3), 10));
        assertEquals(20, ProgressStats.maxMinutes(ProgressStats.dailyBars(days("2026-11-07", 3, 1200), 3), 10));
    }

    private static void reach(List<ProgressDay> chart, String date) {
        for (ProgressDay d : chart) {
            if (d.date.equals(date)) {
                d.goalReached = true;
            }
        }
    }

    @Test
    public void weekMarksRunMondayToSundayAndIgnoreLastWeek() {
        // 2026-11-07 là thứ bảy: tuần này là 02/11 (T2) đến 08/11 (CN). 01/11 là chủ nhật tuần trước, không được tính.
        List<ProgressDay> chart = days("2026-11-07", 10, 600);
        reach(chart, "2026-11-01");
        reach(chart, "2026-11-02");
        reach(chart, "2026-11-04");
        reach(chart, "2026-11-07");

        ProgressStats.DayMark[] marks = ProgressStats.weekMarks(chart);

        assertEquals(7, marks.length);
        assertEquals(ProgressStats.DayMark.REACHED, marks[0]);   // T2
        assertEquals(ProgressStats.DayMark.EMPTY, marks[1]);     // T3 bỏ lỡ
        assertEquals(ProgressStats.DayMark.REACHED, marks[2]);   // T4
        assertEquals(ProgressStats.DayMark.EMPTY, marks[3]);
        assertEquals(ProgressStats.DayMark.EMPTY, marks[4]);
        assertEquals(ProgressStats.DayMark.FLAME, marks[5]);     // T7 = hôm nay, đã đạt
        assertEquals(ProgressStats.DayMark.EMPTY, marks[6]);     // CN chưa tới
    }

    @Test
    public void todayNotYetReachedIsEmptyNotFlame() {
        List<ProgressDay> chart = days("2026-11-07", 7, 600);
        reach(chart, "2026-11-06");

        ProgressStats.DayMark[] marks = ProgressStats.weekMarks(chart);

        assertEquals(ProgressStats.DayMark.REACHED, marks[4]);   // T6 hôm qua
        assertEquals(ProgressStats.DayMark.EMPTY, marks[5]);     // hôm nay chưa đạt
    }

    @Test
    public void weekToDateUsesTheCalendarWeekNotTheLastSevenDays() {
        // thứ bảy: tuần lịch mới đi được 6 ngày (T2..T7), dù biểu đồ có 14 ngày
        List<ProgressDay> saturday = days("2026-11-07", 14, 600);
        reach(saturday, "2026-11-03");
        reach(saturday, "2026-11-01");   // tuần trước: không tính

        assertEquals(6 * 600L, ProgressStats.weekToDateSeconds(saturday));
        assertEquals(1, ProgressStats.weekToDateReached(saturday));
        assertEquals(60, ProgressStats.minutesOf(ProgressStats.weekToDateSeconds(saturday)));

        // thứ hai: tuần mới bắt đầu, chỉ còn đúng hôm nay
        List<ProgressDay> monday = days("2026-11-09", 14, 600);
        assertEquals(600L, ProgressStats.weekToDateSeconds(monday));
        assertEquals(0, ProgressStats.weekToDateReached(monday));
    }

    @Test
    public void weekHelpersSurviveEmptyOrBrokenCharts() {
        List<ProgressDay> empty = new ArrayList<>();
        for (ProgressStats.DayMark mark : ProgressStats.weekMarks(empty)) {
            assertEquals(ProgressStats.DayMark.EMPTY, mark);
        }
        assertEquals(0, ProgressStats.weekToDateSeconds(empty));
        assertEquals(0, ProgressStats.weekToDateReached(empty));

        List<ProgressDay> broken = new ArrayList<>();
        broken.add(day("hôm nay", 0, 600, true));
        for (ProgressStats.DayMark mark : ProgressStats.weekMarks(broken)) {
            assertEquals(ProgressStats.DayMark.EMPTY, mark);
        }
        assertEquals(0, ProgressStats.weekToDateSeconds(broken));
        assertEquals(0, ProgressStats.weekToDateReached(broken));
    }
}

package com.example.pairup.progress;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.example.pairup.network.ApiModels.ProgressDay;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Tính số liệu cho màn Tiến bộ từ biểu đồ {@code chart} của {@code GET /api/progress} (mỗi ngày một phần tử, CŨ NHẤT Ở ĐẦU, ngày cuối là hôm nay).
 * Toàn phần thuần (không dùng Android) để kiểm thử trên JVM. Mọi số phút làm tròn XUỐNG từ số giây (khớp server), tính CẢ buổi với AI lẫn với người.
 */
public final class ProgressStats {

    public static final int WEEK_DAYS = 7;
    public static final int MONTH_DAYS = 30;

    /** Một cột của biểu đồ. {@code highlight} = ngày cuối (hôm nay), được tô viền. */
    public static final class Bar {
        public final String label;
        public final int minutes;
        public final boolean goalReached;
        public final boolean highlight;

        public Bar(String label, int minutes, boolean goalReached, boolean highlight) {
            this.label = label;
            this.minutes = minutes;
            this.goalReached = goalReached;
            this.highlight = highlight;
        }
    }

    private ProgressStats() {
    }

    public static long seconds(@NonNull ProgressDay day) {
        return (long) day.secondsAi + day.secondsHuman;
    }

    /**
     * Giây → phút, làm tròn XUỐNG (89 giây là 1 phút, 119 giây vẫn là 1 phút). Cùng quy tắc với server ({@code doneSeconds / 60}) và màn "Mục tiêu hôm nay":
     * làm tròn lên sẽ khiến 590 giây hiện "10'" ở màn này trong khi mục tiêu vẫn ghi 9/10, chưa đạt.
     */
    public static int minutesOf(long seconds) {
        return (int) (seconds / 60);
    }

    /** Tổng giây của {@code count} ngày CUỐI trong biểu đồ (ít hơn thì lấy hết). */
    public static long lastSeconds(@NonNull List<ProgressDay> chart, int count) {
        long total = 0;
        for (int i = Math.max(0, chart.size() - count); i < chart.size(); i++) {
            total += seconds(chart.get(i));
        }
        return total;
    }

    /** Số ngày đạt mục tiêu trong {@code count} ngày cuối. */
    public static int daysReached(@NonNull List<ProgressDay> chart, int count) {
        int reached = 0;
        for (int i = Math.max(0, chart.size() - count); i < chart.size(); i++) {
            if (chart.get(i).goalReached) {
                reached++;
            }
        }
        return reached;
    }

    /**
     * Phần trăm thay đổi của 7 ngày cuối so với 7 ngày liền trước (ví dụ +12 hoặc -30). Null khi không so được: biểu đồ có chưa đủ 14 ngày,
     * hoặc tuần trước không nói phút nào (chia cho 0, "tăng vô hạn" không có nghĩa). Dựa vào giây chứ không phải phút đã làm tròn.
     */
    @Nullable
    public static Integer weekChangePercent(@NonNull List<ProgressDay> chart) {
        if (chart.size() < 2 * WEEK_DAYS) {
            return null;
        }
        long current = lastSeconds(chart, WEEK_DAYS);
        long previous = 0;
        for (int i = chart.size() - 2 * WEEK_DAYS; i < chart.size() - WEEK_DAYS; i++) {
            previous += seconds(chart.get(i));
        }
        if (previous == 0) {
            return null;
        }
        return (int) Math.round((current - previous) * 100.0 / previous);
    }

    /** Cột cho {@code count} ngày cuối, nhãn là thứ trong tuần (T2 đến CN), ngày cuối được tô viền. */
    public static List<Bar> dailyBars(@NonNull List<ProgressDay> chart, int count) {
        List<Bar> bars = new ArrayList<>();
        int start = Math.max(0, chart.size() - count);
        for (int i = start; i < chart.size(); i++) {
            ProgressDay day = chart.get(i);
            bars.add(new Bar(weekdayLabel(day.date), minutesOf(seconds(day)), day.goalReached, i == chart.size() - 1));
        }
        return bars;
    }

    /**
     * Cột cho cả biểu đồ, gộp theo nhóm 7 ngày TÍNH TỪ NGÀY CUỐI LÙI VỀ TRƯỚC (nhóm cuối là 7 ngày gần nhất); nhãn là ngày đầu nhóm (dd/MM).
     * Dùng cho tab "Tất cả" (90 ngày thành khoảng 13 cột). Nhóm đầu có thể ngắn hơn 7 ngày; {@code goalReached} của nhóm = cả nhóm đều đạt mục tiêu.
     */
    public static List<Bar> weeklyBars(@NonNull List<ProgressDay> chart) {
        List<Bar> bars = new ArrayList<>();
        int end = chart.size();
        List<Bar> reversed = new ArrayList<>();
        while (end > 0) {
            int start = Math.max(0, end - WEEK_DAYS);
            long seconds = 0;
            boolean allReached = true;
            for (int i = start; i < end; i++) {
                seconds += seconds(chart.get(i));
                allReached &= chart.get(i).goalReached;
            }
            reversed.add(new Bar(shortDate(chart.get(start).date), minutesOf(seconds), allReached, end == chart.size()));
            end = start;
        }
        for (int i = reversed.size() - 1; i >= 0; i--) {
            bars.add(reversed.get(i));
        }
        return bars;
    }

    /** Dấu của một ngày trong hàng icon "tuần này" ở màn Hồ sơ. */
    public enum DayMark {
        /** Ngày đã qua và đạt mục tiêu. */
        REACHED,
        /** Hôm nay và đã đạt mục tiêu (ngọn lửa). */
        FLAME,
        /** Chưa đạt, đã bỏ lỡ, hoặc ngày chưa tới. */
        EMPTY
    }

    /** Thứ hai của tuần chứa ngày cuối biểu đồ (hôm nay theo server); null nếu biểu đồ trống hoặc ngày hỏng. */
    @Nullable
    private static LocalDate mondayOfThisWeek(@NonNull List<ProgressDay> chart) {
        if (chart.isEmpty()) {
            return null;
        }
        try {
            LocalDate today = LocalDate.parse(chart.get(chart.size() - 1).date);
            return today.minusDays(today.getDayOfWeek().getValue() - 1);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * 7 dấu từ THỨ HAI đến CHỦ NHẬT của tuần chứa hôm nay (ngày cuối biểu đồ). Ngày chưa tới luôn là {@link DayMark#EMPTY};
     * ngày thiếu trong biểu đồ coi như chưa đạt.
     */
    public static DayMark[] weekMarks(@NonNull List<ProgressDay> chart) {
        DayMark[] marks = new DayMark[WEEK_DAYS];
        java.util.Arrays.fill(marks, DayMark.EMPTY);
        LocalDate monday = mondayOfThisWeek(chart);
        if (monday == null) {
            return marks;
        }
        LocalDate today = LocalDate.parse(chart.get(chart.size() - 1).date);   // đọc được: mondayOfThisWeek vừa đọc thành công
        for (ProgressDay day : chart) {
            try {
                LocalDate date = LocalDate.parse(day.date);
                int index = (int) java.time.temporal.ChronoUnit.DAYS.between(monday, date);
                if (index >= 0 && index < WEEK_DAYS && !date.isAfter(today) && day.goalReached) {
                    marks[index] = date.equals(today) ? DayMark.FLAME : DayMark.REACHED;
                }
            } catch (RuntimeException e) {
                // ngày hỏng: bỏ qua dòng đó
            }
        }
        return marks;
    }

    /** Tổng giây từ thứ hai của tuần này đến hôm nay (khác {@link #lastSeconds}: không lùi 7 ngày mà tính theo tuần lịch, khớp hàng icon). */
    public static long weekToDateSeconds(@NonNull List<ProgressDay> chart) {
        return sumThisWeek(chart, false);
    }

    /** Số ngày đạt mục tiêu từ thứ hai của tuần này đến hôm nay (tối đa 7). */
    public static int weekToDateReached(@NonNull List<ProgressDay> chart) {
        return (int) sumThisWeek(chart, true);
    }

    private static long sumThisWeek(@NonNull List<ProgressDay> chart, boolean countReached) {
        LocalDate monday = mondayOfThisWeek(chart);
        if (monday == null) {
            return 0;
        }
        long total = 0;
        for (ProgressDay day : chart) {
            try {
                LocalDate date = LocalDate.parse(day.date);
                long index = java.time.temporal.ChronoUnit.DAYS.between(monday, date);
                if (index >= 0 && index < WEEK_DAYS) {
                    total += countReached ? (day.goalReached ? 1 : 0) : seconds(day);
                }
            } catch (RuntimeException e) {
                // ngày hỏng: bỏ qua dòng đó
            }
        }
        return total;
    }

    /** "T2" cho thứ hai ... "CN" cho chủ nhật, từ chuỗi yyyy-MM-dd. Ngày không đọc được thì trả "-". */
    public static String weekdayLabel(@Nullable String isoDate) {
        try {
            DayOfWeek dow = LocalDate.parse(isoDate).getDayOfWeek();
            return dow == DayOfWeek.SUNDAY ? "CN" : "T" + (dow.getValue() + 1);
        } catch (RuntimeException e) {
            return "-";
        }
    }

    /** "05/10" từ "2026-10-05". Ngày không đọc được thì trả "-". */
    public static String shortDate(@Nullable String isoDate) {
        try {
            LocalDate d = LocalDate.parse(isoDate);
            return String.format(java.util.Locale.ROOT, "%02d/%02d", d.getDayOfMonth(), d.getMonthValue());
        } catch (RuntimeException e) {
            return "-";
        }
    }

    /** Số phút lớn nhất trong các cột (tối thiểu {@code floor}) để vẽ tỉ lệ chiều cao; luôn dương nên không chia cho 0. */
    public static int maxMinutes(@NonNull List<Bar> bars, int floor) {
        int max = Math.max(1, floor);
        for (Bar bar : bars) {
            max = Math.max(max, bar.minutes);
        }
        return max;
    }
}

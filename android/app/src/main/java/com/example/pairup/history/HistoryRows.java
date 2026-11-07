package com.example.pairup.history;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.example.pairup.network.ApiModels.MatchHistoryItem;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Dựng danh sách của màn Lịch sử luyện tập từ các buổi luyện với người ({@code GET /api/history/matches}, MỚI NHẤT TRƯỚC): chen một dòng tiêu đề mỗi khi
 * sang ngày khác (HÔM NAY, HÔM QUA, hoặc "Thứ 2, 05/10"), và tính ba ô thống kê ở đầu màn. Toàn phần thuần để kiểm thử trên JVM.
 * Ngày tính theo múi giờ truyền vào (giờ máy của người dùng) chứ không theo giờ UTC của server.
 */
public final class HistoryRows {

    public enum Section { TODAY, YESTERDAY, OLDER }

    /** Một dòng của danh sách: hoặc tiêu đề ngày (item null), hoặc một buổi luyện (header = false). */
    public static final class Row {
        public final boolean header;
        public final Section section;
        public final LocalDate date;
        @Nullable
        public final MatchHistoryItem item;

        private Row(boolean header, Section section, LocalDate date, @Nullable MatchHistoryItem item) {
            this.header = header;
            this.section = section;
            this.date = date;
            this.item = item;
        }
    }

    /** Ba ô thống kê: số buổi, tổng phút, số bạn luyện (người đã thành bạn). */
    public static final class Stats {
        public final int sessions;
        public final int minutes;
        public final int friends;

        Stats(int sessions, int minutes, int friends) {
            this.sessions = sessions;
            this.minutes = minutes;
            this.friends = friends;
        }
    }

    private HistoryRows() {
    }

    /** Ngày (theo {@code zone}) của một mốc thời gian ISO-8601; null nếu mốc rỗng hoặc hỏng. */
    @Nullable
    public static LocalDate dateOf(@Nullable String iso, @NonNull ZoneId zone) {
        try {
            return iso == null ? null : Instant.parse(iso).atZone(zone).toLocalDate();
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static Section sectionOf(@NonNull LocalDate date, @NonNull LocalDate today) {
        if (date.equals(today)) {
            return Section.TODAY;
        }
        return date.equals(today.minusDays(1)) ? Section.YESTERDAY : Section.OLDER;
    }

    /** Các dòng theo thứ tự của {@code items}; buổi có {@code startedAt} hỏng bị bỏ qua (không thể xếp vào ngày nào). */
    public static List<Row> build(@NonNull List<MatchHistoryItem> items, @NonNull ZoneId zone, @NonNull LocalDate today) {
        List<Row> rows = new ArrayList<>();
        LocalDate current = null;
        for (MatchHistoryItem item : items) {
            LocalDate date = dateOf(item.startedAt, zone);
            if (date == null) {
                continue;
            }
            if (!date.equals(current)) {
                current = date;
                rows.add(new Row(true, sectionOf(date, today), date, null));
            }
            rows.add(new Row(false, sectionOf(date, today), date, item));
        }
        return rows;
    }

    /** Thống kê trên các buổi ĐÃ TẢI. Buổi chưa vào phòng gọi (không có thời lượng) góp 0 phút nhưng vẫn tính là một buổi. */
    public static Stats stats(@NonNull List<MatchHistoryItem> items) {
        long seconds = 0;
        int friends = 0;
        for (MatchHistoryItem item : items) {
            seconds += item.durationSeconds == null ? 0 : item.durationSeconds;
            if ("FRIENDS".equals(item.friendStatus)) {
                friends++;
            }
        }
        return new Stats(items.size(), (int) (seconds / 60), friends);     // làm tròn xuống, như server và màn Mục tiêu hôm nay
    }

    /** "Thứ 2" đến "Thứ 7", "Chủ nhật". */
    public static String weekdayName(@NonNull DayOfWeek dow) {
        return dow == DayOfWeek.SUNDAY ? "Chủ nhật" : "Thứ " + (dow.getValue() + 1);
    }

    /** "Thứ 2, 05/10" cho tiêu đề của những ngày cũ. */
    public static String olderTitle(@NonNull LocalDate date) {
        return String.format(Locale.ROOT, "%s, %02d/%02d", weekdayName(date.getDayOfWeek()), date.getDayOfMonth(), date.getMonthValue());
    }
}

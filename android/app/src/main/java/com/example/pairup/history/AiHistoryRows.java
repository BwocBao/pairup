package com.example.pairup.history;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.network.ApiModels.AiSession;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * Danh sách tab "Với AI" của màn Lịch sử luyện tập, dựng từ {@code GET /api/ai/sessions} (MỚI NHẤT TRƯỚC): chen tiêu đề ngày (HÔM NAY, HÔM QUA, ngày cũ) và tính
 * ba ô thống kê (hàm thuần, có test {@code AiHistoryRowsTest}). Cách chia ngày dùng chung với {@link HistoryRows}.
 */
public final class AiHistoryRows {

    public static final class Row {
        public final boolean header;
        public final HistoryRows.Section section;
        public final LocalDate date;
        @Nullable
        public final AiSession item;

        private Row(boolean header, HistoryRows.Section section, LocalDate date, @Nullable AiSession item) {
            this.header = header;
            this.section = section;
            this.date = date;
            this.item = item;
        }
    }

    /** Ba ô thống kê: số buổi, tổng phút nói, tổng số lượt nói. */
    public static final class Stats {
        public final int sessions;
        public final int minutes;
        public final int turns;

        Stats(int sessions, int minutes, int turns) {
            this.sessions = sessions;
            this.minutes = minutes;
            this.turns = turns;
        }
    }

    private AiHistoryRows() {
    }

    /** Buổi có {@code startedAt} hỏng bị bỏ qua (không thể xếp vào ngày nào). */
    @NonNull
    public static List<Row> build(@NonNull List<AiSession> items, @NonNull ZoneId zone, @NonNull LocalDate today) {
        List<Row> rows = new ArrayList<>();
        LocalDate current = null;
        for (AiSession item : items) {
            LocalDate date = HistoryRows.dateOf(item.startedAt, zone);
            if (date == null) {
                continue;
            }
            if (!date.equals(current)) {
                current = date;
                rows.add(new Row(true, HistoryRows.sectionOf(date, today), date, null));
            }
            rows.add(new Row(false, HistoryRows.sectionOf(date, today), date, item));
        }
        return rows;
    }

    /** Thống kê trên các buổi ĐÃ TẢI. Phút làm tròn xuống như server. */
    @NonNull
    public static Stats stats(@NonNull List<AiSession> items) {
        long seconds = 0;
        int turns = 0;
        for (AiSession item : items) {
            seconds += Math.max(0, item.speakingSeconds);
            turns += Math.max(0, item.turnCount);
        }
        return new Stats(items.size(), (int) (seconds / 60), turns);
    }
}

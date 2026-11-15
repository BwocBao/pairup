package com.example.pairup.match;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Ba cờ trình độ chấp nhận của màn Luyện với người (matchSame, matchLower, matchHigher) và dải trình độ để hiện ("Ghép cùng với người từ B1 đến B2"). Lớp thuần (không dùng Android)
 * để kiểm thử trên JVM.
 *
 * <p>Server ghép theo BẬC, không theo từng mức. Có 6 mức (A1, A2, B1, B2, C1, C2) nhưng chỉ 3 bậc: A (A1 và A2), B (B1 và B2), C (C1 và C2). Ba cờ nghĩa là
 * {@code same} = cùng bậc với mình, {@code lower} = MỌI bậc thấp hơn, {@code higher} = MỌI bậc cao hơn. Màn hình có đúng ba nút "Cùng bậc / Thấp hơn / Cao hơn" (chọn nhiều, theo
 * đặc tả), mỗi nút là một cờ, nên giao diện và server khớp nhau từng nút. Server yêu cầu bật ít nhất một cờ ({@link Flags#isNone()} để kiểm).</p>
 */
public final class MatchRange {

    /** Ba cờ trình độ gửi lên server. */
    public static final class Flags {
        public final boolean same;
        public final boolean lower;
        public final boolean higher;

        public Flags(boolean same, boolean lower, boolean higher) {
            this.same = same;
            this.lower = lower;
            this.higher = higher;
        }

        /** Không cờ nào bật: server từ chối (cần ít nhất một). */
        public boolean isNone() {
            return !same && !lower && !higher;
        }
    }

    /** Hai mức của từng bậc: A, B, C. */
    private static final String[][] TIERS = {{"A1", "A2"}, {"B1", "B2"}, {"C1", "C2"}};

    private MatchRange() {
    }

    /**
     * Các dải trình độ ghép được với người ở mức {@code level} khi bật các cờ {@code flags}, mỗi dải là {mức thấp nhất, mức cao nhất}, từ thấp lên cao.
     * Thường chỉ một dải (B1 chỉ cùng bậc = {B1, B2}; B1 cả ba cờ = {A1, C2}); hai dải khi các bậc được chọn không liền nhau
     * (B1 chỉ thấp hơn và cao hơn, bỏ cùng bậc = {A1, A2} và {C1, C2}). Mức lạ (không phải A1 đến C2) hoặc không cờ nào bật thì một dải gồm chính mức đó.
     */
    @NonNull
    public static List<String[]> levelSpans(@Nullable String level, @NonNull Flags flags) {
        List<String[]> spans = new ArrayList<>();
        int mine = tierOf(level);
        if (mine >= 0) {
            int start = -1;
            for (int tier = 0; tier <= TIERS.length; tier++) {
                boolean accepted = tier < TIERS.length && (tier == mine ? flags.same : tier < mine ? flags.lower : flags.higher);
                if (accepted && start < 0) {
                    start = tier;                                            // mở một dải
                } else if (!accepted && start >= 0) {
                    spans.add(new String[]{TIERS[start][0], TIERS[tier - 1][1]});   // đóng dải ở bậc liền trước
                    start = -1;
                }
            }
        }
        if (spans.isEmpty()) {
            String shown = level == null ? "" : level;
            spans.add(new String[]{shown, shown});
        }
        return spans;
    }

    /** Bậc (0 = A, 1 = B, 2 = C) của một mức như "B1"; -1 nếu không hợp lệ. */
    static int tierOf(@Nullable String level) {
        if (level == null || level.length() != 2) {
            return -1;
        }
        switch (level.charAt(0)) {
            case 'A':
                return 0;
            case 'B':
                return 1;
            case 'C':
                return 2;
            default:
                return -1;
        }
    }
}

package com.example.pairup.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.network.ApiModels.AiScenario;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Tìm, lọc và sắp xếp chủ đề cho màn "Tất cả chủ đề" (hàm thuần, có test {@code TopicBrowserTest}).
 *
 * <p>Làm ngay trên máy vì danh mục chỉ vài chục dòng: tải một lần, gõ tới đâu lọc tới đó, không gọi server mỗi phím.</p>
 */
public final class TopicBrowser {

    public enum Sort {
        EASY_FIRST,
        HARD_FIRST,
        NAME,
        SHORT_FIRST
    }

    private TopicBrowser() {
    }

    /**
     * @param query từ khóa tìm trong tên, bối cảnh và việc cần làm (không phân biệt hoa thường); rỗng là không lọc
     * @param level A1..C2, null là mọi trình độ
     * @param goal  DAILY, TRAVEL, WORK, EXAM, FUN; null là mọi mục tiêu
     */
    @NonNull
    public static List<AiScenario> apply(@NonNull List<AiScenario> all, @Nullable String query, @Nullable String level,
                                         @Nullable String goal, @NonNull Sort sort) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<AiScenario> result = new ArrayList<>();
        for (AiScenario s : all) {
            if (s == null || s.id == null) {
                continue;
            }
            if (level != null && !level.equals(s.level)) {
                continue;
            }
            if (goal != null && (s.goals == null || !s.goals.contains(goal))) {
                continue;
            }
            if (!q.isEmpty() && !contains(s.title, q) && !contains(s.setting, q) && !contains(s.learnerGoal, q)) {
                continue;
            }
            result.add(s);
        }
        result.sort(comparator(sort));
        return result;
    }

    private static boolean contains(@Nullable String text, @NonNull String lowerQuery) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(lowerQuery);
    }

    private static Comparator<AiScenario> comparator(Sort sort) {
        Comparator<AiScenario> byName = Comparator.comparing((AiScenario s) -> text(s.title), String.CASE_INSENSITIVE_ORDER);
        Comparator<AiScenario> byLevel = Comparator.comparing((AiScenario s) -> text(s.level));
        switch (sort) {
            case HARD_FIRST:
                return byLevel.reversed().thenComparing(byName);
            case NAME:
                return byName;
            case SHORT_FIRST:
                return Comparator.comparingInt((AiScenario s) -> firstNumber(s.estimatedMinutes)).thenComparing(byLevel).thenComparing(byName);
            case EASY_FIRST:
            default:
                return byLevel.thenComparing(byName);
        }
    }

    private static String text(@Nullable String value) {
        return value == null ? "" : value;
    }

    /** "5-10" thành 5; không đọc được thì xếp cuối. */
    static int firstNumber(@Nullable String minutes) {
        int value = 0;
        boolean found = false;
        String s = text(minutes).trim();
        for (int i = 0; i < s.length() && Character.isDigit(s.charAt(i)); i++) {
            value = value * 10 + (s.charAt(i) - '0');
            found = true;
        }
        return found ? value : Integer.MAX_VALUE;
    }
}

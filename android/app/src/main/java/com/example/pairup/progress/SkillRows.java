package com.example.pairup.progress;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.network.ApiModels.ProgressSkills;
import com.example.pairup.network.ApiModels.Skill;

import java.util.ArrayList;
import java.util.List;

/**
 * Các dòng của khối "Kỹ năng so với tuần trước" ở màn Tiến bộ, dựng từ {@code skills} của {@code GET /api/progress} (hàm thuần, có test {@code SkillRowsTest}).
 *
 * <p>Quy ước của server: tuần không có điểm nào thì số tuần đó là null, và {@code change} là null khi thiếu một trong hai tuần: khi đó ẩn phần "so với tuần trước"
 * chứ không hiện 0. {@code change} đã tính trên hai số làm tròn đang hiển thị, nên app KHÔNG tự trừ lại.</p>
 */
public final class SkillRows {

    public enum Kind { GRAMMAR, VOCABULARY, FLUENCY, PRONUNCIATION }

    public enum Direction { UP, DOWN, FLAT, NONE }

    public static final class Row {
        public final Kind kind;
        /** Điểm tuần này (0..100); null nếu tuần này chưa có. */
        @Nullable
        public final Integer score;
        /** Điểm tuần trước; null nếu tuần trước chưa có. */
        @Nullable
        public final Integer previous;
        /** Thay đổi so với tuần trước; null nếu không so được. */
        @Nullable
        public final Integer change;

        Row(Kind kind, @Nullable Integer score, @Nullable Integer previous, @Nullable Integer change) {
            this.kind = kind;
            this.score = score;
            this.previous = previous;
            this.change = change;
        }

        @NonNull
        public Direction direction() {
            if (change == null) {
                return Direction.NONE;
            }
            return change > 0 ? Direction.UP : change < 0 ? Direction.DOWN : Direction.FLAT;
        }

        /** "▲ +4", "▼ -3", "0"; rỗng nếu không so được. */
        @NonNull
        public String changeLabel() {
            if (change == null) {
                return "";
            }
            if (change > 0) {
                return "\u25B2 +" + change;
            }
            if (change < 0) {
                return "\u25BC " + change;       // đã có dấu trừ
            }
            return "0";
        }
    }

    private SkillRows() {
    }

    /**
     * Bốn dòng theo thứ tự ngữ pháp, từ vựng, lưu loát, phát âm. Danh sách RỖNG khi chưa có gì để hiện (skills null, hoặc không kỹ năng nào có điểm
     * ở tuần nào): màn hình hiện dòng "chưa có buổi AI nào có điểm". Tuần này chưa có mà tuần trước có thì vẫn hiện, điểm tuần này là "-".
     */
    @NonNull
    public static List<Row> build(@Nullable ProgressSkills skills) {
        List<Row> rows = new ArrayList<>();
        if (skills == null) {
            return rows;
        }
        rows.add(of(Kind.GRAMMAR, skills.grammar));
        rows.add(of(Kind.VOCABULARY, skills.vocabulary));
        rows.add(of(Kind.FLUENCY, skills.fluency));
        rows.add(of(Kind.PRONUNCIATION, skills.pronunciation));
        for (Row row : rows) {
            if (row.score != null || row.previous != null) {
                return rows;
            }
        }
        return new ArrayList<>();
    }

    private static Row of(Kind kind, @Nullable Skill skill) {
        return skill == null ? new Row(kind, null, null, null) : new Row(kind, skill.thisWeek, skill.lastWeek, skill.change);
    }
}

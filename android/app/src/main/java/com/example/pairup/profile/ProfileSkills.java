package com.example.pairup.profile;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.network.ApiModels.AverageSkills;
import com.example.pairup.progress.SkillRows.Kind;

import java.util.ArrayList;
import java.util.List;

/**
 * Các dòng của khối "KỸ NĂNG TRUNG BÌNH" ở màn Hồ sơ, dựng từ {@code averageSkills} của {@code GET /api/progress} (hàm thuần, có test {@code ProfileSkillsTest}).
 * Thứ tự theo thiết kế Figma (phát âm, ngữ pháp, từ vựng) rồi lưu loát. Chưa có điểm nào thì danh sách RỖNG (màn hiện dòng "chưa có buổi AI nào có điểm"):
 * không bịa số.
 */
public final class ProfileSkills {

    public static final class Row {
        public final Kind kind;
        /** Điểm 0..100; null nếu kỹ năng này chưa có mẫu (hiện dấu gạch, thanh rỗng). */
        @Nullable
        public final Integer score;

        Row(Kind kind, @Nullable Integer score) {
            this.kind = kind;
            this.score = score;
        }

        /** Phần trăm cho thanh tiến độ, luôn trong 0..100. */
        public int progress() {
            return score == null ? 0 : Math.max(0, Math.min(100, score));
        }
    }

    private ProfileSkills() {
    }

    @NonNull
    public static List<Row> build(@Nullable AverageSkills skills) {
        List<Row> rows = new ArrayList<>();
        if (skills == null) {
            return rows;
        }
        rows.add(new Row(Kind.PRONUNCIATION, skills.pronunciation));
        rows.add(new Row(Kind.GRAMMAR, skills.grammar));
        rows.add(new Row(Kind.VOCABULARY, skills.vocabulary));
        rows.add(new Row(Kind.FLUENCY, skills.fluency));
        for (Row row : rows) {
            if (row.score != null) {
                return rows;
            }
        }
        return new ArrayList<>();
    }
}

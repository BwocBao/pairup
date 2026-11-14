package com.example.pairup.ai;

import androidx.annotation.NonNull;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Bộ câu hỏi cố định của bài xếp trình độ - Figma 412:2758 / 417:2510.
 *
 * <p>Ba câu, mỗi câu người học trả lời bằng tiếng Anh. Khi có backend, danh sách này sẽ được
 * thay bằng bộ câu hỏi do server trả về; màn hình không phải sửa.</p>
 */
public final class LevelTestQuestions {

    public static final int COUNT = 3;

    private static final List<String> QUESTIONS = Collections.unmodifiableList(Arrays.asList(
            "Hi! Can you tell me a little about yourself?",
            "Describe your favorite place in your city.",
            "What do you like to do in your free time?"));

    /**
     * Chủ đề giả để dùng chung {@link PracticeSession} và {@link FakeTutorEngine}: câu mở đầu là
     * câu 1, các câu sau là follow-up.
     */
    private static final PracticeTopic TOPIC = new PracticeTopic(
            "level_test",
            "Kiểm tra trình độ",
            "LEVEL TEST",
            "5 minutes",
            0,
            "",
            QUESTIONS.get(0),
            QUESTIONS.subList(1, QUESTIONS.size()),
            Collections.emptyList(),
            "");

    private LevelTestQuestions() {
    }

    @NonNull
    public static PracticeTopic topic() {
        return TOPIC;
    }

    /** Câu thứ {@code index} (0-based); ngoài phạm vi thì kẹp về câu cuối. */
    @NonNull
    public static String questionAt(int index) {
        int safe = Math.max(0, Math.min(index, QUESTIONS.size() - 1));
        return QUESTIONS.get(safe);
    }
}

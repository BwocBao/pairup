package com.example.pairup.ai;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.home.HomeTopic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Một chủ đề luyện nói với gia sư AI.
 *
 * <p>Phần nội dung (tình huống, câu mở đầu, các câu hỏi tiếp theo, từ vựng) là dữ liệu mẫu
 * cố định theo Figma, để chạy được toàn bộ luồng khi chưa có backend. Khi có LLM thật, chỉ cần
 * thay {@link FakeTutorEngine} bằng bản gọi API, không phải sửa màn hình.</p>
 */
public final class PracticeTopic {

    private final String id;
    private final String name;
    private final String levelLabel;
    private final String minutesLabel;
    private final int imageRes;
    private final String scenario;
    private final String openingQuestion;
    private final List<String> followUpQuestions;
    private final List<String> vocabulary;
    private final String tip;

    public PracticeTopic(@NonNull String id,
                         @NonNull String name,
                         @NonNull String levelLabel,
                         @NonNull String minutesLabel,
                         @DrawableRes int imageRes,
                         @NonNull String scenario,
                         @NonNull String openingQuestion,
                         @NonNull List<String> followUpQuestions,
                         @NonNull List<String> vocabulary,
                         @NonNull String tip) {
        this.id = id;
        this.name = name;
        this.levelLabel = levelLabel;
        this.minutesLabel = minutesLabel;
        this.imageRes = imageRes;
        this.scenario = scenario;
        this.openingQuestion = openingQuestion;
        this.followUpQuestions = Collections.unmodifiableList(new ArrayList<>(followUpQuestions));
        this.vocabulary = Collections.unmodifiableList(new ArrayList<>(vocabulary));
        this.tip = tip;
    }

    @NonNull
    public String getId() {
        return id;
    }

    @NonNull
    public String getName() {
        return name;
    }

    @NonNull
    public String getLevelLabel() {
        return levelLabel;
    }

    @NonNull
    public String getMinutesLabel() {
        return minutesLabel;
    }

    @DrawableRes
    public int getImageRes() {
        return imageRes;
    }

    /** Mô tả tình huống bằng tiếng Việt, hiện ở màn chi tiết chủ đề. */
    @NonNull
    public String getScenario() {
        return scenario;
    }

    /** Câu AI hỏi đầu tiên, soạn sẵn nên không cần gọi LLM. */
    @NonNull
    public String getOpeningQuestion() {
        return openingQuestion;
    }

    /**
     * Câu AI hỏi ở lượt thứ {@code index} (0 là câu đầu tiên sau câu mở đầu).
     * Hết kịch bản thì lặp lại câu cuối để buổi luyện không bị kẹt.
     */
    @NonNull
    public String questionAt(int index) {
        if (followUpQuestions.isEmpty()) {
            return openingQuestion;
        }
        int safe = Math.max(0, Math.min(index, followUpQuestions.size() - 1));
        return followUpQuestions.get(safe);
    }

    /** Toàn bộ câu hỏi của kịch bản, dùng cho kết quả gợi ý. */
    @NonNull
    public List<String> getFollowUpQuestions() {
        return followUpQuestions;
    }

    @NonNull
    public List<String> getVocabulary() {
        return vocabulary;
    }

    /** Gợi ý cải thiện hiển thị cuối màn kết quả. */
    @NonNull
    public String getTip() {
        return tip;
    }

    @Nullable
    public static String levelLabelOf(@NonNull HomeTopic topic) {
        switch (topic.getLevel()) {
            case EASY:
                return "EASY";
            case MEDIUM:
                return "MEDIUM";
            case HARD:
                return "HARD";
            default:
                return "EASY";
        }
    }
}

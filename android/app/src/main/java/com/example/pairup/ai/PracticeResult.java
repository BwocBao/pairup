package com.example.pairup.ai;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Kết quả một buổi luyện, dùng cho màn "Nhận xét buổi luyện".
 *
 * <p>Số liệu tạm tính tại máy từ dữ liệu của buổi luyện; khi có backend, API sẽ trả về cùng
 * cấu trúc này để màn kết quả không phải đổi.</p>
 */
public final class PracticeResult {

    private final String topicId;
    private final String topicName;
    private final int score;
    private final int wordsPerMinute;
    private final int mistakes;
    private final int newWords;
    private final int durationSeconds;
    private final String tip;
    private final List<TutorCorrection> corrections;
    private final List<String> vocabulary;

    public PracticeResult(@NonNull String topicId,
                          @NonNull String topicName,
                          int score,
                          int wordsPerMinute,
                          int mistakes,
                          int newWords,
                          int durationSeconds,
                          @NonNull String tip,
                          @NonNull List<TutorCorrection> corrections,
                          @NonNull List<String> vocabulary) {
        this.topicId = topicId;
        this.topicName = topicName;
        this.score = score;
        this.wordsPerMinute = wordsPerMinute;
        this.mistakes = mistakes;
        this.newWords = newWords;
        this.durationSeconds = durationSeconds;
        this.tip = tip;
        this.corrections = Collections.unmodifiableList(new ArrayList<>(corrections));
        this.vocabulary = Collections.unmodifiableList(new ArrayList<>(vocabulary));
    }

    /** Tính điểm tạm theo độ lưu loát, số lượt nói và số lỗi. */
    @NonNull
    public static PracticeResult from(@NonNull PracticeSession session) {
        PracticeTopic topic = session.getTopic();
        int minutes = Math.max(1, (int) Math.ceil(session.getElapsedSeconds() / 60.0));
        int wpm = Math.round(session.getSpokenWords() / (float) minutes);

        int score = 62
                + Math.min(24, wpm / 5)
                + Math.min(10, session.getUserTurnCount() * 2)
                - session.getMistakeCount() * 3;
        score = Math.max(40, Math.min(98, score));

        return new PracticeResult(
                topic.getId(),
                topic.getName(),
                score,
                wpm,
                session.getMistakeCount(),
                topic.getVocabulary().size(),
                (int) session.getElapsedSeconds(),
                topic.getTip(),
                session.getCorrections(),
                topic.getVocabulary());
    }

    @NonNull
    public String getTopicId() {
        return topicId;
    }

    @NonNull
    public String getTopicName() {
        return topicName;
    }

    public int getScore() {
        return score;
    }

    public int getWordsPerMinute() {
        return wordsPerMinute;
    }

    public int getMistakes() {
        return mistakes;
    }

    public int getNewWords() {
        return newWords;
    }

    public int getDurationSeconds() {
        return durationSeconds;
    }

    @NonNull
    public String getTip() {
        return tip;
    }

    @NonNull
    public List<TutorCorrection> getCorrections() {
        return corrections;
    }

    @NonNull
    public List<String> getVocabulary() {
        return vocabulary;
    }
}

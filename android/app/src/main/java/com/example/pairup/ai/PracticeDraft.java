package com.example.pairup.ai;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Ảnh chụp một buổi luyện bị bỏ dở, đủ để màn Trang chủ hiện "Tiếp tục buổi trước" và mở lại
 * đúng chỗ người học đã dừng.
 *
 * <p>Chỉ lưu trong bộ nhớ (chưa có backend), cùng cách với {@link PracticeStore}. Khi có API,
 * lớp này sẽ được thay bằng bản ghi lấy từ server.</p>
 */
public final class PracticeDraft {

    private final String topicId;
    private final int userTurns;
    private final int totalQuestions;
    private final int spokenWords;
    private final long elapsedSeconds;
    private final String lastAiLine;
    private final List<TutorCorrection> corrections;

    public PracticeDraft(@NonNull String topicId,
                         int userTurns,
                         int totalQuestions,
                         int spokenWords,
                         long elapsedSeconds,
                         @NonNull String lastAiLine,
                         @NonNull List<TutorCorrection> corrections) {
        this.topicId = topicId;
        this.userTurns = Math.max(0, userTurns);
        this.totalQuestions = Math.max(1, totalQuestions);
        this.spokenWords = Math.max(0, spokenWords);
        this.elapsedSeconds = Math.max(0L, elapsedSeconds);
        this.lastAiLine = lastAiLine;
        this.corrections = Collections.unmodifiableList(new ArrayList<>(corrections));
    }

    /** Chụp lại trạng thái hiện tại của một buổi luyện. */
    @NonNull
    public static PracticeDraft from(@NonNull PracticeSession session) {
        PracticeTopic topic = session.getTopic();
        return new PracticeDraft(topic.getId(),
                session.getUserTurnCount(),
                1 + topic.getFollowUpQuestions().size(),
                session.getSpokenWords(),
                session.getElapsedSeconds(),
                session.getCurrentAiLine(),
                session.getCorrections());
    }

    /**
     * Buổi luyện mẫu để màn Trang chủ luôn có dữ liệu hiển thị khi chưa có backend:
     * chủ đề Ordering food, đã trả lời 4/7 câu (khoảng 57%, gần với 60% trong Figma 417:2973).
     */
    @NonNull
    public static PracticeDraft sample() {
        PracticeTopic topic = PracticeTopics.getOrDefault("ordering_food");
        int total = 1 + topic.getFollowUpQuestions().size();
        int turns = Math.min(4, total - 1);
        return new PracticeDraft(topic.getId(), turns, total, 0, 95L,
                topic.questionAt(Math.max(0, turns - 1)), Collections.emptyList());
    }

    @NonNull
    public String getTopicId() {
        return topicId;
    }

    /** Tên chủ đề để hiện ở thẻ Trang chủ và trong dialog. */
    @NonNull
    public String getTopicName() {
        return PracticeTopics.getOrDefault(topicId).getName();
    }

    public int getUserTurns() {
        return userTurns;
    }

    public int getTotalQuestions() {
        return totalQuestions;
    }

    public int getSpokenWords() {
        return spokenWords;
    }

    public long getElapsedSeconds() {
        return elapsedSeconds;
    }

    @NonNull
    public String getLastAiLine() {
        return lastAiLine;
    }

    @NonNull
    public List<TutorCorrection> getCorrections() {
        return corrections;
    }

    /** Phần trăm đã hoàn thành, dùng cho thanh tiến độ trong dialog. */
    public int getProgressPercent() {
        return Math.max(0, Math.min(100, Math.round(userTurns * 100f / totalQuestions)));
    }
}

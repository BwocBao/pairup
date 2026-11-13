package com.example.pairup.ai;

import android.os.SystemClock;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Trạng thái một buổi luyện nói: lịch sử hội thoại, các lỗi đã sửa và số liệu để tính điểm. */
public final class PracticeSession {

    private final PracticeTopic topic;
    private final List<TutorTurn> history = new ArrayList<>();
    private final List<TutorCorrection> corrections = new ArrayList<>();
    private final long startedAtMillis;
    private int spokenWords;
    private int userTurns;

    public PracticeSession(@NonNull PracticeTopic topic) {
        this.topic = topic;
        this.startedAtMillis = SystemClock.elapsedRealtime();
        history.add(new TutorTurn(TutorTurn.ROLE_AI, topic.getOpeningQuestion()));
    }

    @NonNull
    public PracticeTopic getTopic() {
        return topic;
    }

    @NonNull
    public String getCurrentAiLine() {
        for (int i = history.size() - 1; i >= 0; i--) {
            TutorTurn turn = history.get(i);
            if (!turn.isUser()) {
                return turn.getText();
            }
        }
        return topic.getOpeningQuestion();
    }

    /** Ghi lại câu người học vừa nói và phản hồi của AI. */
    public void addExchange(@NonNull String transcript, @NonNull TutorReply reply) {
        String said = transcript.trim();
        history.add(new TutorTurn(TutorTurn.ROLE_USER, said));
        userTurns++;
        spokenWords += countWords(said);
        if (reply.getCorrection() != null) {
            corrections.add(reply.getCorrection());
        }
        history.add(new TutorTurn(TutorTurn.ROLE_AI, reply.getReply()));
    }

    @NonNull
    public List<TutorTurn> getHistory() {
        return Collections.unmodifiableList(history);
    }

    @NonNull
    public List<TutorCorrection> getCorrections() {
        return Collections.unmodifiableList(corrections);
    }

    public int getMistakeCount() {
        return corrections.size();
    }

    public int getUserTurnCount() {
        return userTurns;
    }

    public int getSpokenWords() {
        return spokenWords;
    }

    public long getElapsedSeconds() {
        return Math.max(1L, (SystemClock.elapsedRealtime() - startedAtMillis) / 1000L);
    }

    @NonNull
    public String getElapsedLabel() {
        long seconds = getElapsedSeconds();
        return String.format(Locale.US, "%1$02d : %2$02d", seconds / 60, seconds % 60);
    }

    private static int countWords(@NonNull String text) {
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return 0;
        }
        return trimmed.split("\\s+").length;
    }
}

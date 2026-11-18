package com.example.pairup.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.network.ApiModels.AiFeedback;
import com.example.pairup.network.ApiModels.AiFeedbackError;
import com.example.pairup.network.ApiModels.AiNewWord;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Nhận xét một buổi luyện để hiện ở màn kết quả, dựng từ {@link AiFeedback} của server (hàm thuần, có test {@code PracticeResultTest}).
 *
 * <p>{@code status}: PENDING (server đang chấm, hỏi lại sau), OK, INSUFFICIENT (nói quá ít để chấm) hoặc FAILED (chấm lỗi). Chỉ OK mới có điểm.</p>
 */
public final class PracticeResult {

    public static final String PENDING = "PENDING";
    public static final String OK = "OK";
    public static final String INSUFFICIENT = "INSUFFICIENT";
    public static final String FAILED = "FAILED";

    private final String status;
    private final int score;
    private final int wordsPerMinute;
    private final int mistakes;
    private final List<String> newWords;
    private final String tip;
    private final List<TutorCorrection> corrections;
    @Nullable
    private final Integer deltaVsPrevious;
    @Nullable
    private final String levelUpTo;
    private final List<String> strengths;
    @Nullable
    private final String vocabComment;

    private PracticeResult(String status, int score, int wordsPerMinute, int mistakes, List<String> newWords, String tip,
                           List<TutorCorrection> corrections, @Nullable Integer deltaVsPrevious, @Nullable String levelUpTo,
                           List<String> strengths, @Nullable String vocabComment) {
        this.status = status;
        this.score = score;
        this.wordsPerMinute = wordsPerMinute;
        this.mistakes = mistakes;
        this.newWords = Collections.unmodifiableList(newWords);
        this.tip = tip;
        this.corrections = Collections.unmodifiableList(corrections);
        this.deltaVsPrevious = deltaVsPrevious;
        this.levelUpTo = levelUpTo;
        this.strengths = Collections.unmodifiableList(strengths);
        this.vocabComment = vocabComment;
    }

    /** Dựng từ nhận xét của server. Trường thiếu thì lấy giá trị an toàn (0, danh sách rỗng), status lạ coi như FAILED. */
    @NonNull
    public static PracticeResult from(@NonNull AiFeedback feedback) {
        String status = feedback.status == null ? FAILED : feedback.status;
        if (!PENDING.equals(status) && !OK.equals(status) && !INSUFFICIENT.equals(status)) {
            status = FAILED;
        }
        List<TutorCorrection> corrections = new ArrayList<>();
        if (feedback.errors != null) {
            for (AiFeedbackError error : feedback.errors) {
                if (error != null && error.original != null && error.corrected != null) {
                    corrections.add(new TutorCorrection(error.original, error.corrected, error.explanationVi == null ? "" : error.explanationVi));
                }
            }
        }
        List<String> words = new ArrayList<>();
        if (feedback.newWords != null) {
            for (AiNewWord word : feedback.newWords) {
                if (word != null && word.word != null && !word.word.isEmpty()) {
                    words.add(word.word);
                }
            }
        }
        List<String> strengths = new ArrayList<>();
        if (feedback.strengths != null) {
            for (String strength : feedback.strengths) {
                if (strength != null && !strength.isEmpty()) {
                    strengths.add(strength);
                }
            }
        }
        int score = feedback.scoreTotal == null ? 0 : Math.max(0, Math.min(100, feedback.scoreTotal));
        int wpm = feedback.wpm == null ? 0 : (int) Math.round(feedback.wpm);
        int mistakes = feedback.errorCount != null ? feedback.errorCount : corrections.size();
        String levelUpTo = feedback.levelUp == null ? null : feedback.levelUp.toLevel;
        return new PracticeResult(status, score, Math.max(0, wpm), Math.max(0, mistakes), words,
                feedback.suggestion == null ? "" : feedback.suggestion, corrections, feedback.deltaVsPrevious, levelUpTo, strengths,
                feedback.vocabCommentVi);
    }

    public boolean isPending() {
        return PENDING.equals(status);
    }

    public boolean isOk() {
        return OK.equals(status);
    }

    @NonNull
    public String getStatus() {
        return status;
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
        return newWords.size();
    }

    @NonNull
    public List<String> getVocabulary() {
        return newWords;
    }

    /** Gợi ý cải thiện (tiếng Việt, từ server); rỗng nếu không có. */
    @NonNull
    public String getTip() {
        return tip;
    }

    @NonNull
    public List<TutorCorrection> getCorrections() {
        return corrections;
    }

    /** Chênh điểm so với buổi trước cùng chủ đề (dương là tiến bộ); null nếu chưa có buổi trước. */
    @Nullable
    public Integer getDeltaVsPrevious() {
        return deltaVsPrevious;
    }

    /** Trình độ mới nếu buổi này làm người học lên trình độ (ví dụ "B2"); null nếu không. */
    @Nullable
    public String getLevelUpTo() {
        return levelUpTo;
    }

    @NonNull
    public List<String> getStrengths() {
        return strengths;
    }

    @Nullable
    public String getVocabComment() {
        return vocabComment;
    }
}

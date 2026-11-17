package com.pairup.ai.scoring;

import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Trọng số và hằng số của công thức chấm điểm buổi luyện AI (đặc tả mục "Chấm điểm buổi luyện AI"). Đọc từ cấu hình {@code pairup.ai.score.*};
 * mọi giá trị có mặc định theo đặc tả nên không cấu hình gì vẫn chạy đúng. Đổi công thức thì đổi {@link #scoreVersion()} để biết điểm cũ
 * được chấm theo bản nào (điểm đã lưu KHÔNG bao giờ được tính lại).
 *
 * Mọi tham số có tên rõ ràng để {@link ScoreCalculator} (hàm thuần, không phụ thuộc Spring) dùng trực tiếp và test được bằng {@link #defaults()}.
 */
@Component
public class ScoreRules {

    private final String scoreVersion;
    private final double weightGrammar;
    private final double weightVocab;
    private final double weightFluency;
    private final double weightPronunciation;
    private final double minErrorConfidence;
    private final double errorPenaltyPer100Words;
    private final int diversityWindow;
    private final double sentenceTargetWords;
    private final double wpmShare;
    private final double unclearThreshold;
    private final double unclearPenalty;
    private final int minTurns;
    private final int minWords;
    private final int minSeconds;
    private final Map<String, int[]> wpmRanges;

    public ScoreRules(
            @Value("${pairup.ai.score.version:v1}") String scoreVersion,
            @Value("${pairup.ai.score.weight-grammar:0.35}") double weightGrammar,
            @Value("${pairup.ai.score.weight-vocab:0.25}") double weightVocab,
            @Value("${pairup.ai.score.weight-fluency:0.25}") double weightFluency,
            @Value("${pairup.ai.score.weight-pronunciation:0.15}") double weightPronunciation,
            @Value("${pairup.ai.score.min-error-confidence:0.7}") double minErrorConfidence,
            @Value("${pairup.ai.score.error-penalty-per-100-words:5}") double errorPenaltyPer100Words,
            @Value("${pairup.ai.score.diversity-window:50}") int diversityWindow,
            @Value("${pairup.ai.score.sentence-target-words:8}") double sentenceTargetWords,
            @Value("${pairup.ai.score.wpm-share:0.7}") double wpmShare,
            @Value("${pairup.ai.score.unclear-threshold:0.5}") double unclearThreshold,
            @Value("${pairup.ai.score.unclear-penalty:30}") double unclearPenalty,
            @Value("${pairup.ai.score.min-turns:3}") int minTurns,
            @Value("${pairup.ai.score.min-words:40}") int minWords,
            @Value("${pairup.ai.score.min-seconds:60}") int minSeconds,
            @Value("${pairup.ai.score.wpm-a:60-90}") String wpmA,
            @Value("${pairup.ai.score.wpm-b:90-130}") String wpmB,
            @Value("${pairup.ai.score.wpm-c:120-160}") String wpmC) {
        this.scoreVersion = scoreVersion;
        this.weightGrammar = weightGrammar;
        this.weightVocab = weightVocab;
        this.weightFluency = weightFluency;
        this.weightPronunciation = weightPronunciation;
        this.minErrorConfidence = minErrorConfidence;
        this.errorPenaltyPer100Words = errorPenaltyPer100Words;
        this.diversityWindow = Math.max(2, diversityWindow);
        this.sentenceTargetWords = sentenceTargetWords;
        this.wpmShare = wpmShare;
        this.unclearThreshold = unclearThreshold;
        this.unclearPenalty = unclearPenalty;
        this.minTurns = minTurns;
        this.minWords = minWords;
        this.minSeconds = minSeconds;
        this.wpmRanges = Map.of("A", range(wpmA), "B", range(wpmB), "C", range(wpmC));
    }

    /** Bộ hằng số mặc định theo đặc tả (dùng trong test của công thức). */
    public static ScoreRules defaults() {
        return new ScoreRules("v1", 0.35, 0.25, 0.25, 0.15, 0.7, 5, 50, 8, 0.7, 0.5, 30, 3, 40, 60, "60-90", "90-130", "120-160");
    }

    private static int[] range(String text) {
        String[] parts = text.trim().split("-");
        if (parts.length != 2) {
            throw new IllegalArgumentException("Khoảng tốc độ phải có dạng 60-90, nhận được: " + text);
        }
        int lo = Integer.parseInt(parts[0].trim());
        int hi = Integer.parseInt(parts[1].trim());
        if (lo <= 0 || hi < lo) {
            throw new IllegalArgumentException("Khoảng tốc độ không hợp lệ: " + text);
        }
        return new int[] {lo, hi};
    }

    public String scoreVersion() {
        return scoreVersion;
    }

    public double weightGrammar() {
        return weightGrammar;
    }

    public double weightVocab() {
        return weightVocab;
    }

    public double weightFluency() {
        return weightFluency;
    }

    public double weightPronunciation() {
        return weightPronunciation;
    }

    /** Chỉ thẻ sửa lỗi có độ tin cậy từ mức này trở lên mới tính là lỗi (để lỗi nhận nhầm không làm mất điểm). */
    public double minErrorConfidence() {
        return minErrorConfidence;
    }

    public double errorPenaltyPer100Words() {
        return errorPenaltyPer100Words;
    }

    /** Độ dài đoạn (số từ) để tính độ đa dạng từ vựng, để buổi dài và buổi ngắn so sánh công bằng. */
    public int diversityWindow() {
        return diversityWindow;
    }

    public double sentenceTargetWords() {
        return sentenceTargetWords;
    }

    /** Phần của điểm lưu loát đến từ tốc độ nói (phần còn lại đến từ độ dài câu). */
    public double wpmShare() {
        return wpmShare;
    }

    /** Lượt có độ tin cậy nhận dạng giọng dưới mức này là "máy nghe chưa rõ": không tính lỗi ngữ pháp và bị trừ điểm phát âm. */
    public double unclearThreshold() {
        return unclearThreshold;
    }

    /** Số điểm phát âm bị trừ nhiều nhất (khi TẤT CẢ các lượt đều nghe chưa rõ). */
    public double unclearPenalty() {
        return unclearPenalty;
    }

    public int minTurns() {
        return minTurns;
    }

    public int minWords() {
        return minWords;
    }

    public int minSeconds() {
        return minSeconds;
    }

    /** Khoảng tốc độ mục tiêu (từ/phút) {@code {thấp, cao}} theo bậc của trình độ (A1, A2 là bậc A; B1, B2 là B; C1, C2 là C). */
    public int[] wpmRangeFor(String level) {
        String band = level == null || level.isBlank() ? "B" : level.trim().substring(0, 1).toUpperCase(Locale.ROOT);
        return wpmRanges.getOrDefault(band, wpmRanges.get("B"));
    }
}

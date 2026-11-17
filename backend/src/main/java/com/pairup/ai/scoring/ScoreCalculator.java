package com.pairup.ai.scoring;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Công thức chấm điểm buổi luyện AI. Các HÀM THUẦN: cùng đầu vào luôn ra cùng điểm, không gọi CSDL, mạng hay AI, nên test được từng con số.
 *
 * Nguyên tắc (đặc tả): MÁY tính điểm bằng công thức cố định; AI chỉ cung cấp một chỉ số thành phần (mức phù hợp của từ vựng, 0-100) và nhận xét chữ.
 * Người dùng không thể "xin điểm" bằng lời, vì lời của họ chỉ đi vào các phép đếm bên dưới.
 *
 * <pre>
 * Ngữ pháp  35%  100 - 5 x (số lỗi chắc chắn trên 100 từ), 0..100. Chỉ tính thẻ có confidence &gt;= 0,7; lượt "máy nghe chưa rõ" bị bỏ khỏi phép tính
 * Từ vựng   25%  trung bình của (độ đa dạng x 100) và (mức phù hợp do AI chấm); độ đa dạng = tỷ lệ từ khác nhau trong cửa sổ 50 từ, lấy trung bình
 * Lưu loát  25%  70% điểm tốc độ nói (nằm trong khoảng mục tiêu của trình độ thì 100, lệch thì giảm tuyến tính) + 30% điểm độ dài câu trung bình
 * Phát âm   15%  100 x độ tin cậy nhận dạng giọng nói trung bình, trừ tối đa 30 khi mọi lượt nghe chưa rõ
 * </pre>
 *
 * Tiêu chí KHÔNG có dữ liệu (ví dụ app không gửi độ tin cậy giọng nói) thì để null và bị BỎ khỏi điểm tổng; trọng số của các tiêu chí còn lại được chia lại
 * cho tổng bằng 1, thay vì tính tiêu chí đó là 0 điểm (không phạt người dùng vì app thiếu dữ liệu).
 */
@Component
public final class ScoreCalculator {

    /** Từ = chuỗi chữ cái hoặc chữ số, cho phép dấu nháy giữa từ (don't, it's). */
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+(?:['’][\\p{L}]+)*");
    private static final Pattern SENTENCE_END = Pattern.compile("[.!?]+");

    private final ScoreRules rules;

    public ScoreCalculator(ScoreRules rules) {
        this.rules = rules;
    }

    /** Một lượt nói đã ra chữ, kèm số đo app báo và thẻ sửa lỗi (nếu có). */
    public record Turn(String text, Double sttConfidence, Double speakingSeconds, boolean hasError, int errorCount, Double correctionConfidence) {
    }

    /** Kết quả. Mỗi điểm là null khi không đủ dữ liệu để tính tiêu chí đó. {@code wpm} null khi app không báo thời gian nói. */
    public record Result(Integer total, Integer grammar, Integer vocab, Integer fluency, Integer pronunciation,
                         Double wpm, int wordCount, int errorCount, String label) {
    }

    /** Số liệu đếm được của buổi (để quyết định có đủ dữ liệu chấm không, và để ghi vào bản nhận xét kể cả khi không chấm). */
    public record Stats(int turns, int words, double seconds) {
    }

    // ------------------------------------------------------------------ đủ dữ liệu để chấm?

    public Stats stats(List<Turn> turns) {
        int count = 0;
        int words = 0;
        double seconds = 0;
        for (Turn t : turns) {
            int w = wordsOf(t.text()).size();
            if (w == 0) {
                continue;
            }
            count++;
            words += w;
            if (t.speakingSeconds() != null && t.speakingSeconds() > 0) {
                seconds += t.speakingSeconds();
            }
        }
        return new Stats(count, words, seconds);
    }

    /** Tối thiểu {@code min-turns} lượt nói VÀ ({@code min-words} từ HOẶC {@code min-seconds} giây nói). */
    public boolean enoughData(Stats s) {
        return s.turns() >= rules.minTurns() && (s.words() >= rules.minWords() || s.seconds() >= rules.minSeconds());
    }

    // ------------------------------------------------------------------ điểm

    /**
     * Chấm một buổi ĐỦ dữ liệu ({@link #enoughData}). {@code level} là trình độ lúc bắt đầu buổi (chọn khoảng tốc độ mục tiêu);
     * {@code vocabAppropriateness} là mức phù hợp từ vựng AI chấm (0..100, đã được server kiểm tra).
     */
    public Result score(List<Turn> turns, String level, double vocabAppropriateness) {
        List<Turn> spoken = turns.stream().filter(t -> !wordsOf(t.text()).isEmpty()).toList();
        Stats stats = stats(spoken);

        Integer grammar = null;
        int errors = 0;
        List<Turn> clear = spoken.stream().filter(t -> !isUnclear(t)).toList();
        int clearWords = clear.stream().mapToInt(t -> wordsOf(t.text()).size()).sum();
        for (Turn t : clear) {
            if (isConfidentError(t)) {
                errors += Math.max(1, t.errorCount());
            }
        }
        if (clearWords > 0) {
            grammar = round(clamp(100 - rules.errorPenaltyPer100Words() * errors * 100.0 / clearWords));
        }

        List<String> allWords = new ArrayList<>();
        spoken.forEach(t -> allWords.addAll(wordsOf(t.text())));
        double diversity = mattr(allWords, rules.diversityWindow());
        Integer vocab = round(clamp((diversity * 100 + clamp(vocabAppropriateness)) / 2));

        Double wpm = stats.seconds() > 0 ? stats.words() / (stats.seconds() / 60.0) : null;
        double sentenceScore = sentenceScore(spoken);
        double fluency = wpm == null ? sentenceScore
                : rules.wpmShare() * wpmScore(wpm, rules.wpmRangeFor(level)) + (1 - rules.wpmShare()) * sentenceScore;

        Integer pronunciation = pronunciation(spoken);

        Integer total = weightedTotal(grammar, vocab, round(clamp(fluency)), pronunciation);
        return new Result(total, grammar, vocab, round(clamp(fluency)), pronunciation, wpm, stats.words(), errors, total == null ? null : label(total));
    }

    /** Xếp loại hiển thị: từ 90 "Xuất sắc", 80-89 "Rất tốt", 65-79 "Tốt", 50-64 "Khá", dưới 50 "Cần cố gắng". */
    public static String label(int total) {
        if (total >= 90) {
            return "Xuất sắc";
        }
        if (total >= 80) {
            return "Rất tốt";
        }
        if (total >= 65) {
            return "Tốt";
        }
        if (total >= 50) {
            return "Khá";
        }
        return "Cần cố gắng";
    }

    // ------------------------------------------------------------------ các phần

    private boolean isUnclear(Turn t) {
        return t.sttConfidence() != null && t.sttConfidence() < rules.unclearThreshold();
    }

    /** Thẻ báo có lỗi và đủ tin cậy. Thiếu độ tin cậy thì KHÔNG tính (thà bỏ sót lỗi còn hơn trừ điểm oan). */
    private boolean isConfidentError(Turn t) {
        return t.hasError() && t.correctionConfidence() != null && t.correctionConfidence() >= rules.minErrorConfidence();
    }

    /**
     * Độ đa dạng từ vựng: tỷ lệ từ khác nhau (không phân biệt hoa thường) tính trên các đoạn {@code diversity-window} từ liên tiếp rồi lấy trung bình
     * (MATTR), nên buổi dài không bị thấp điểm chỉ vì dài (tỷ lệ từ khác nhau trên cả bài luôn giảm khi bài dài ra). Ít từ hơn một đoạn thì tính trên cả bài.
     * Nói lặp nguyên câu nhiều lần thì rất thấp. Trả 0..1.
     */
    static double mattr(List<String> words, int window) {
        if (words.isEmpty()) {
            return 0;
        }
        if (words.size() <= window) {
            return new HashSet<>(words).size() / (double) words.size();
        }
        double sum = 0;
        int windows = words.size() - window + 1;
        for (int i = 0; i < windows; i++) {
            sum += new HashSet<>(words.subList(i, i + window)).size() / (double) window;
        }
        return sum / windows;
    }

    /** Điểm tốc độ: trong khoảng mục tiêu thì 100; thấp hơn thì tỷ lệ với khoảng đạt được (0 từ/phút là 0); cao hơn thì giảm tuyến tính (gấp đôi mức cao là 0). */
    static double wpmScore(double wpm, int[] range) {
        int lo = range[0];
        int hi = range[1];
        if (wpm >= lo && wpm <= hi) {
            return 100;
        }
        if (wpm < lo) {
            return clamp(100.0 * wpm / lo);
        }
        return clamp(100.0 - 100.0 * (wpm - hi) / hi);
    }

    /** Điểm độ dài câu: số từ trung bình mỗi câu so với mức mục tiêu (mặc định 8 từ là đủ điểm); câu một hai từ thì thấp. Câu tách bằng . ! ? (không có dấu thì mỗi lượt là một câu). */
    private double sentenceScore(List<Turn> spoken) {
        int sentences = 0;
        int words = 0;
        for (Turn t : spoken) {
            for (String s : SENTENCE_END.split(t.text())) {
                int w = wordsOf(s).size();
                if (w > 0) {
                    sentences++;
                    words += w;
                }
            }
        }
        if (sentences == 0) {
            return 0;
        }
        return clamp(100.0 * (words / (double) sentences) / rules.sentenceTargetWords());
    }

    /** Phát âm (ước lượng): 100 x độ tin cậy trung bình, trừ điểm theo tỷ lệ lượt nghe chưa rõ. null khi không lượt nào có độ tin cậy. */
    private Integer pronunciation(List<Turn> spoken) {
        List<Double> confidences = spoken.stream().map(Turn::sttConfidence).filter(c -> c != null).toList();
        if (confidences.isEmpty()) {
            return null;
        }
        double avg = confidences.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        long unclear = confidences.stream().filter(c -> c < rules.unclearThreshold()).count();
        return round(clamp(100 * avg - rules.unclearPenalty() * unclear / confidences.size()));
    }

    private Integer weightedTotal(Integer grammar, Integer vocab, Integer fluency, Integer pronunciation) {
        double sum = 0;
        double weights = 0;
        if (grammar != null) {
            sum += rules.weightGrammar() * grammar;
            weights += rules.weightGrammar();
        }
        if (vocab != null) {
            sum += rules.weightVocab() * vocab;
            weights += rules.weightVocab();
        }
        if (fluency != null) {
            sum += rules.weightFluency() * fluency;
            weights += rules.weightFluency();
        }
        if (pronunciation != null) {
            sum += rules.weightPronunciation() * pronunciation;
            weights += rules.weightPronunciation();
        }
        return weights == 0 ? null : round(clamp(sum / weights));
    }

    // ------------------------------------------------------------------ tiện ích

    /** Tách từ, đổi chữ thường, chuẩn hóa dấu nháy cong. Dùng chung với phần đếm số từ ở worker. */
    public static List<String> wordsOf(String text) {
        List<String> words = new ArrayList<>();
        if (text == null) {
            return words;
        }
        Matcher m = WORD.matcher(text);
        while (m.find()) {
            words.add(m.group().toLowerCase(Locale.ROOT).replace('’', '\''));
        }
        return words;
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(100, v));
    }

    private static int round(double v) {
        return (int) Math.round(v);
    }
}

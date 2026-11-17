package com.pairup.ai.scoring;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.ai.scoring.ScoreCalculator.Result;
import com.pairup.ai.scoring.ScoreCalculator.Turn;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Công thức chấm điểm là HÀM THUẦN nên test từng con số bằng tay, không cần Spring hay CSDL. Mọi giá trị mong đợi được tính tay theo đặc tả
 * (ngữ pháp 35%, từ vựng 25%, lưu loát 25%, phát âm 15%); số liệu trong chú thích từng test.
 */
class ScoreCalculatorTest {

    private final ScoreCalculator calc = new ScoreCalculator(ScoreRules.defaults());

    // ------------------------------------------------------------------ hàm hỗ trợ

    /** n từ KHÁC NHAU, bắt đầu từ {@code from}: "w0 w1 w2 ...". */
    private static String words(int from, int n) {
        return String.join(" ", IntStream.range(from, from + n).mapToObj(i -> "w" + i).toList());
    }

    private static Turn plain(String text) {
        return new Turn(text, null, null, false, 0, null);
    }

    private static Turn spoken(String text, Double stt, Double seconds) {
        return new Turn(text, stt, seconds, false, 0, null);
    }

    private static Turn withError(String text, Double stt, int errorCount, Double confidence) {
        return new Turn(text, stt, null, true, errorCount, confidence);
    }

    /** Bốn lượt, mỗi lượt 25 từ khác nhau (100 từ), mỗi lượt có độ tin cậy giọng 0,9 và nói 15 giây (tổng 60 giây, 100 từ/phút). */
    private static List<Turn> hundredWordSession(int errors) {
        List<Turn> turns = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            boolean err = i < errors;
            turns.add(new Turn(words(i * 25, 25), 0.9, 15.0, err, err ? 1 : 0, err ? 0.9 : null));
        }
        return turns;
    }

    private static List<Turn> withoutStt(List<Turn> turns) {
        return turns.stream().map(t -> new Turn(t.text(), null, t.speakingSeconds(), t.hasError(), t.errorCount(), t.correctionConfidence())).toList();
    }

    // ------------------------------------------------------------------ đủ dữ liệu để chấm

    @Test
    void threeTurnsAndFortyWordsIsEnough() {
        List<Turn> turns = List.of(plain(words(0, 14)), plain(words(14, 14)), plain(words(28, 14)));
        assertThat(calc.stats(turns)).isEqualTo(new ScoreCalculator.Stats(3, 42, 0));
        assertThat(calc.enoughData(calc.stats(turns))).isTrue();
    }

    @Test
    void tooFewTurnsIsNotEnoughEvenWithManyWords() {
        List<Turn> turns = List.of(plain(words(0, 40)), plain(words(40, 40)));
        assertThat(calc.enoughData(calc.stats(turns))).isFalse();
    }

    @Test
    void tooFewWordsIsNotEnoughUnlessSpokenForSixtySeconds() {
        List<Turn> shortAndQuick = List.of(spoken("hi there", null, 10.0), spoken("ok sure", null, 10.0), spoken("yes", null, 10.0));
        assertThat(calc.enoughData(calc.stats(shortAndQuick))).isFalse();
        List<Turn> shortButLong = List.of(spoken("hi there", null, 30.0), spoken("ok sure", null, 20.0), spoken("yes", null, 10.0));
        assertThat(calc.enoughData(calc.stats(shortButLong))).as("đủ 60 giây nói thì không cần 40 từ").isTrue();
    }

    @Test
    void blankTurnsDoNotCountAsTurns() {
        List<Turn> turns = List.of(plain(words(0, 30)), plain("   "), plain("..."), plain(words(30, 30)));
        assertThat(calc.stats(turns).turns()).isEqualTo(2);
        assertThat(calc.enoughData(calc.stats(turns))).isFalse();
    }

    // ------------------------------------------------------------------ ngữ pháp

    @Test
    void grammarLosesFivePointsPerConfidentErrorPerHundredWords() {
        // 100 từ, 2 lỗi chắc chắn: 100 - 5 x 2 = 90
        Result r = calc.score(hundredWordSession(2), "B1", 80);
        assertThat(r.grammar()).isEqualTo(90);
        assertThat(r.errorCount()).isEqualTo(2);
        assertThat(r.wordCount()).isEqualTo(100);
    }

    @Test
    void lowConfidenceCorrectionsAreNotCountedAsErrors() {
        List<Turn> turns = new ArrayList<>(hundredWordSession(0));
        turns.set(0, withError(words(0, 25), 0.9, 3, 0.6));        // AI không chắc: bỏ qua
        turns.set(1, withError(words(25, 25), 0.9, 1, null));      // thiếu độ tin cậy: bỏ qua
        Result r = calc.score(turns, "B1", 80);
        assertThat(r.grammar()).isEqualTo(100);
        assertThat(r.errorCount()).isZero();
    }

    @Test
    void errorAtExactlyTheConfidenceThresholdIsCounted() {
        List<Turn> turns = new ArrayList<>(hundredWordSession(0));
        turns.set(0, withError(words(0, 25), 0.9, 1, 0.7));
        assertThat(calc.score(turns, "B1", 80).errorCount()).isEqualTo(1);
    }

    @Test
    void errorCountOfZeroOnAFlaggedTurnStillCountsAsOne() {
        List<Turn> turns = new ArrayList<>(hundredWordSession(0));
        turns.set(0, withError(words(0, 25), 0.9, 0, 0.9));
        assertThat(calc.score(turns, "B1", 80).errorCount()).isEqualTo(1);
    }

    @Test
    void multipleErrorsInOneTurnAllCount() {
        List<Turn> turns = new ArrayList<>(hundredWordSession(0));
        turns.set(0, withError(words(0, 25), 0.9, 3, 0.9));
        Result r = calc.score(turns, "B1", 80);
        assertThat(r.errorCount()).isEqualTo(3);
        assertThat(r.grammar()).isEqualTo(85);
    }

    @Test
    @DisplayName("Câu máy nghe chưa rõ không bị tính là lỗi, và các từ của nó không làm loãng phép tính")
    void unclearTurnsAreLeftOutOfGrammar() {
        List<Turn> turns = new ArrayList<>(hundredWordSession(0));
        turns.add(withError(words(100, 25), 0.3, 5, 0.95));       // 0,3 < 0,5: nghe chưa rõ
        Result r = calc.score(turns, "B1", 80);
        assertThat(r.grammar()).isEqualTo(100);
        assertThat(r.errorCount()).isZero();
    }

    @Test
    void grammarFloorsAtZero() {
        List<Turn> turns = List.of(withError("go go go go go go go go go go", 0.9, 5, 0.9), plain("a b c"), plain("d e f"));
        // 16 từ, 5 lỗi: 100 - 5 x 5 x 100 / 16 là số âm, kẹp ở 0
        assertThat(calc.score(turns, "B1", 80).grammar()).isZero();
    }

    @Test
    void grammarIsNullWhenEveryTurnIsUnclear() {
        List<Turn> turns = List.of(spoken(words(0, 20), 0.2, 10.0), spoken(words(20, 20), 0.3, 10.0), spoken(words(40, 20), 0.1, 10.0));
        assertThat(calc.score(turns, "B1", 80).grammar()).isNull();
    }

    // ------------------------------------------------------------------ từ vựng

    @Test
    void allDifferentWordsGiveFullDiversity() {
        // đa dạng 100, phù hợp 80: (100 + 80) / 2 = 90
        assertThat(calc.score(hundredWordSession(0), "B1", 80).vocab()).isEqualTo(90);
    }

    @Test
    void repeatingTheSameSentenceScoresLowDiversity() {
        String sentence = "I like coffee very much";
        List<Turn> turns = List.of(plain(sentence + " " + sentence + " " + sentence + " " + sentence + " " + sentence),
                plain(sentence + " " + sentence + " " + sentence + " " + sentence + " " + sentence), plain(sentence));
        // 55 từ, 5 từ khác nhau trong mỗi cửa sổ 50 từ: đa dạng 0,1; (10 + 80) / 2 = 45
        assertThat(calc.score(turns, "B1", 80).vocab()).isEqualTo(45);
    }

    @Test
    void diversityIsCaseInsensitive() {
        assertThat(ScoreCalculator.wordsOf("Go go GO")).containsExactly("go", "go", "go");
        List<Turn> turns = List.of(plain("Go go GO go"), plain("Go go GO go"), plain("GO GO GO GO"));
        // 12 từ giống hệt nhau: đa dạng 1/12; (8,33 + 60) / 2 = 34,17 -> 34
        assertThat(calc.score(turns, "B1", 60).vocab()).isEqualTo(34);
    }

    @Test
    void aLongSessionIsNotPenalisedJustForBeingLong() {
        List<Turn> turns = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            turns.add(plain(words(i * 25, 25)));           // 200 từ, toàn bộ khác nhau
        }
        assertThat(calc.score(turns, "B1", 80).vocab()).isEqualTo(90);
    }

    @Test
    void movingWindowAverageOnRepeatedPair() {
        List<String> ab = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            ab.add("a");
            ab.add("b");
        }
        assertThat(ScoreCalculator.mattr(ab, 50)).isCloseTo(2 / 50.0, org.assertj.core.api.Assertions.within(1e-9));
        assertThat(ScoreCalculator.mattr(List.of("a", "b", "a"), 50)).isCloseTo(2 / 3.0, org.assertj.core.api.Assertions.within(1e-9));
        assertThat(ScoreCalculator.mattr(List.of(), 50)).isZero();
    }

    // ------------------------------------------------------------------ lưu loát

    @Test
    void speakingPaceInsideTheLevelRangeIsFullMarks() {
        // B1: 90-130 từ/phút. 100 từ trong 60 giây = 100 từ/phút; câu trung bình 25 từ (đủ điểm): lưu loát = 0,7 x 100 + 0,3 x 100
        Result r = calc.score(hundredWordSession(0), "B1", 80);
        assertThat(r.wpm()).isEqualTo(100.0);
        assertThat(r.fluency()).isEqualTo(100);
    }

    @Test
    void theSamePaceIsTooFastForABeginner() {
        // A2: 60-90. 100 từ/phút vượt 10: 100 - 100 x 10 / 90 = 88,9; lưu loát = 0,7 x 88,9 + 30 = 92,2 -> 92
        assertThat(calc.score(hundredWordSession(0), "A2", 80).fluency()).isEqualTo(92);
    }

    @Test
    void speakingFarTooSlowIsPenalisedProportionally() {
        // 100 từ trong 240 giây = 25 từ/phút, B1 thấp nhất 90: 100 x 25 / 90 = 27,8; lưu loát = 0,7 x 27,8 + 30 = 49,4 -> 49
        List<Turn> slow = hundredWordSession(0).stream().map(t -> new Turn(t.text(), t.sttConfidence(), 60.0, false, 0, null)).toList();
        Result r = calc.score(slow, "B1", 80);
        assertThat(r.wpm()).isEqualTo(25.0);
        assertThat(r.fluency()).isEqualTo(49);
    }

    @Test
    void paceBoundariesOfTheScoringCurve() {
        int[] b1 = {90, 130};
        assertThat(ScoreCalculator.wpmScore(90, b1)).isEqualTo(100);
        assertThat(ScoreCalculator.wpmScore(130, b1)).isEqualTo(100);
        assertThat(ScoreCalculator.wpmScore(45, b1)).isEqualTo(50);
        assertThat(ScoreCalculator.wpmScore(0, b1)).isZero();
        assertThat(ScoreCalculator.wpmScore(195, b1)).isEqualTo(50);
        assertThat(ScoreCalculator.wpmScore(260, b1)).isZero();
        assertThat(ScoreCalculator.wpmScore(900, b1)).as("kẹp ở 0, không âm").isZero();
    }

    @Test
    void withoutSpeakingTimeFluencyIsJustSentenceLength() {
        List<Turn> turns = withoutStt(hundredWordSession(0)).stream().map(t -> plain(t.text())).toList();
        Result r = calc.score(turns, "B1", 80);
        assertThat(r.wpm()).as("app không báo thời gian nói thì không có tốc độ").isNull();
        assertThat(r.fluency()).isEqualTo(100);     // câu dài 25 từ, đủ điểm
    }

    @Test
    void veryShortSentencesScoreLowOnSentenceLength() {
        // mỗi lượt 2 từ, 20 lượt: câu trung bình 2 từ, 100 x 2 / 8 = 25; không có thời gian nói nên lưu loát = 25
        List<Turn> turns = IntStream.range(0, 20).mapToObj(i -> plain("w" + i + " ok")).toList();
        assertThat(calc.score(turns, "B1", 80).fluency()).isEqualTo(25);
    }

    @Test
    void sentencesAreSplitOnPunctuation() {
        // "Hello. How are you today? I am fine." = 1, 4 và 3 từ: trung bình 8/3 = 2,67 từ; 100 x 2,67 / 8 = 33,3 -> 33
        List<Turn> turns = List.of(plain("Hello. How are you today? I am fine."), plain("Hello. How are you today? I am fine."), plain("Hello. How are you today? I am fine."));
        assertThat(calc.score(turns, "B1", 80).fluency()).isEqualTo(33);
    }

    // ------------------------------------------------------------------ phát âm

    @Test
    void pronunciationIsAverageSpeechRecognitionConfidence() {
        assertThat(calc.score(hundredWordSession(0), "B1", 80).pronunciation()).isEqualTo(90);
    }

    @Test
    void unclearTurnsLowerPronunciationFurther() {
        // độ tin cậy 0,9; 0,9; 0,9; 0,4 -> trung bình 0,775 = 77,5; một trong bốn lượt nghe chưa rõ (dưới 0,5): trừ 30 x 1/4 = 7,5 -> 70
        List<Turn> turns = new ArrayList<>(hundredWordSession(0));
        turns.set(3, new Turn(words(75, 25), 0.4, 15.0, false, 0, null));
        assertThat(calc.score(turns, "B1", 80).pronunciation()).isEqualTo(70);
    }

    @Test
    void pronunciationBottomsOutWhenEverythingIsUnclear() {
        List<Turn> turns = hundredWordSession(0).stream().map(t -> new Turn(t.text(), 0.4, 15.0, false, 0, null)).toList();
        // 40 - 30 x 4/4 = 10
        assertThat(calc.score(turns, "B1", 80).pronunciation()).isEqualTo(10);
    }

    @Test
    void pronunciationIsNullWhenTheAppSentNoConfidence() {
        assertThat(calc.score(withoutStt(hundredWordSession(0)), "B1", 80).pronunciation()).isNull();
    }

    // ------------------------------------------------------------------ điểm tổng

    @Test
    void totalIsTheWeightedSumOfTheFourCriteria() {
        // ngữ pháp 90 (2 lỗi), từ vựng (100 + 60)/2 = 80, lưu loát 100, phát âm 90: 0,35x90 + 0,25x80 + 0,25x100 + 0,15x90 = 31,5 + 20 + 25 + 13,5 = 90
        Result r = calc.score(hundredWordSession(2), "B1", 60);
        assertThat(r.grammar()).isEqualTo(90);
        assertThat(r.vocab()).isEqualTo(80);
        assertThat(r.fluency()).isEqualTo(100);
        assertThat(r.pronunciation()).isEqualTo(90);
        assertThat(r.total()).isEqualTo(90);
        assertThat(r.label()).isEqualTo("Xuất sắc");
    }

    @Test
    void totalIsRoundedToAnInteger() {
        // ngữ pháp 80 (4 lỗi), từ vựng (100 + 70)/2 = 85, lưu loát 100, phát âm 90: 28 + 21,25 + 25 + 13,5 = 87,75 -> 88
        Result r = calc.score(hundredWordSession(4), "B1", 70);
        assertThat(r.grammar()).isEqualTo(80);
        assertThat(r.vocab()).isEqualTo(85);
        assertThat(r.total()).isEqualTo(88);
        assertThat(r.label()).isEqualTo("Rất tốt");
    }

    @Test
    @DisplayName("Thiếu dữ liệu phát âm thì bỏ tiêu chí đó và chia lại trọng số, không tính là 0 điểm")
    void missingCriterionIsDroppedAndWeightsRenormalised() {
        // như trên nhưng không có độ tin cậy giọng: (28 + 21,25 + 25) / (0,35 + 0,25 + 0,25) = 74,25 / 0,85 = 87,35 -> 87
        // (nếu tính phát âm là 0 điểm thì tổng chỉ còn 74,25: bị phạt oan vì app thiếu dữ liệu)
        Result r = calc.score(withoutStt(hundredWordSession(4)), "B1", 70);
        assertThat(r.pronunciation()).isNull();
        assertThat(r.total()).isEqualTo(87);
    }

    @Test
    @DisplayName("AI chỉ quyết định MỘT chỉ số thành phần: đổi nhận xét của AI từ tệ nhất sang tốt nhất chỉ dịch điểm tổng tối đa 12,5 điểm")
    void theAiCanMoveTheTotalByAtMostItsOwnShare() {
        Result worst = calc.score(hundredWordSession(2), "B1", 0);
        Result best = calc.score(hundredWordSession(2), "B1", 100);
        assertThat(best.grammar()).isEqualTo(worst.grammar());
        assertThat(best.fluency()).isEqualTo(worst.fluency());
        assertThat(best.pronunciation()).isEqualTo(worst.pronunciation());
        assertThat(best.vocab() - worst.vocab()).isEqualTo(50);   // từ vựng chỉ có một nửa đến từ AI
        assertThat(best.total() - worst.total()).isLessThanOrEqualTo(13);   // 25% x 50 = 12,5
    }

    @Test
    void sameInputAlwaysGivesTheSameScore() {
        Result a = calc.score(hundredWordSession(3), "B2", 73);
        Result b = calc.score(hundredWordSession(3), "B2", 73);
        assertThat(a).isEqualTo(b);
    }

    // ------------------------------------------------------------------ xếp loại, tách từ

    @Test
    void labelsFollowTheSpecThresholds() {
        assertThat(ScoreCalculator.label(100)).isEqualTo("Xuất sắc");
        assertThat(ScoreCalculator.label(90)).isEqualTo("Xuất sắc");
        assertThat(ScoreCalculator.label(89)).isEqualTo("Rất tốt");
        assertThat(ScoreCalculator.label(80)).isEqualTo("Rất tốt");
        assertThat(ScoreCalculator.label(79)).isEqualTo("Tốt");
        assertThat(ScoreCalculator.label(65)).isEqualTo("Tốt");
        assertThat(ScoreCalculator.label(64)).isEqualTo("Khá");
        assertThat(ScoreCalculator.label(50)).isEqualTo("Khá");
        assertThat(ScoreCalculator.label(49)).isEqualTo("Cần cố gắng");
        assertThat(ScoreCalculator.label(0)).isEqualTo("Cần cố gắng");
    }

    @Test
    void wordSplittingKeepsApostrophesAndDropsPunctuation() {
        assertThat(ScoreCalculator.wordsOf("Don't stop—it’s fine, 3 times!")).containsExactly("don't", "stop", "it's", "fine", "3", "times");
        assertThat(ScoreCalculator.wordsOf(null)).isEmpty();
        assertThat(ScoreCalculator.wordsOf("... ,, !!")).isEmpty();
    }
}

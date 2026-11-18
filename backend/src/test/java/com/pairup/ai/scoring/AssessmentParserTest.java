package com.pairup.ai.scoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pairup.ai.scoring.AssessmentParser.InvalidAssessmentException;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * Kiểm tra câu trả lời THÔ của AI cho nhận xét cuối buổi theo feedback.v1: mô hình hay trả sai định dạng nên mọi thứ không đúng mẫu đều bị từ chối (không đoán sửa).
 */
class AssessmentParserTest {

    private final AssessmentParser parser = new AssessmentParser(JsonMapper.builder().build());

    private static final String VALID = "{\"vocab_score\":80,\"vocab_comment_vi\":\"Từ vựng phù hợp\","
            + "\"new_words\":[{\"word\":\"itinerary\",\"meaning_vi\":\"lịch trình\",\"example\":\"Here is my itinerary.\"},{\"word\":\"layover\",\"meaning_vi\":\"quá cảnh\",\"example\":\"A short layover.\"}],"
            + "\"strengths_vi\":[\"Nói rõ ý\"],"
            + "\"recurring_errors\":[{\"type\":\"article\",\"example\":\"I have reservation\",\"tip_vi\":\"Thêm a\"}],"
            + "\"suggestion_vi\":\"Luyện thêm thì quá khứ\"}";

    private static String score(String s) {
        return "{\"vocab_score\":" + s + ",\"suggestion_vi\":\"x\"}";
    }

    private static String withField(String field) {
        return "{\"vocab_score\":80,\"suggestion_vi\":\"x\"," + field + "}";
    }

    private void rejects(String json) {
        assertThatThrownBy(() -> parser.parse(json)).as(json).isInstanceOf(InvalidAssessmentException.class);
    }

    @Test
    void validReplyIsParsedFieldByField() {
        Assessment a = parser.parse(VALID);
        assertThat(a.vocabScore()).isEqualTo(80);
        assertThat(a.vocabCommentVi()).isEqualTo("Từ vựng phù hợp");
        assertThat(a.newWords()).extracting(Assessment.NewWord::word).containsExactly("itinerary", "layover");
        assertThat(a.newWords().get(0).meaningVi()).isEqualTo("lịch trình");
        assertThat(a.newWords().get(0).example()).isEqualTo("Here is my itinerary.");
        assertThat(a.strengthsVi()).containsExactly("Nói rõ ý");
        assertThat(a.recurringErrors()).hasSize(1);
        assertThat(a.recurringErrors().get(0).type()).isEqualTo("article");
        assertThat(a.recurringErrors().get(0).example()).isEqualTo("I have reservation");
        assertThat(a.recurringErrors().get(0).tipVi()).isEqualTo("Thêm a");
        assertThat(a.suggestionVi()).isEqualTo("Luyện thêm thì quá khứ");
    }

    @Test
    void boundaryScoresAndDecimalsAreAcceptedAndRounded() {
        assertThat(parser.parse(score("0")).vocabScore()).isZero();
        assertThat(parser.parse(score("100")).vocabScore()).isEqualTo(100);
        assertThat(parser.parse(score("72.4")).vocabScore()).isEqualTo(72);
        assertThat(parser.parse(score("72.6")).vocabScore()).isEqualTo(73);
    }

    @Test
    @DisplayName("vocab_score = null (AI cho rằng buổi quá ít nội dung) là hợp lệ và nghĩa là không có điểm; vắng hẳn trường thì sai")
    void aNullScoreMeansTheSessionHasNoScore() {
        Assessment a = parser.parse("{\"vocab_score\":null,\"suggestion_vi\":\"Hãy nói nhiều hơn\"}");
        assertThat(a.vocabScore()).isNull();
        assertThat(a.suggestionVi()).isEqualTo("Hãy nói nhiều hơn");
        rejects("{\"suggestion_vi\":\"x\"}");
    }

    @Test
    void optionalFieldsMayBeMissingOrNull() {
        Assessment a = parser.parse("{\"vocab_score\":50,\"suggestion_vi\":\"x\",\"strengths_vi\":null,\"new_words\":null,\"recurring_errors\":null,\"vocab_comment_vi\":null}");
        assertThat(a.vocabCommentVi()).isEmpty();
        assertThat(a.newWords()).isEmpty();
        assertThat(a.strengthsVi()).isEmpty();
        assertThat(a.recurringErrors()).isEmpty();
    }

    @Test
    void anObjectInTheListMayOmitItsOptionalFields() {
        Assessment a = parser.parse(withField("\"new_words\":[{\"word\":\"latte\"}],\"recurring_errors\":[{\"type\":\"tense\"}]"));
        assertThat(a.newWords().get(0).meaningVi()).isEmpty();
        assertThat(a.newWords().get(0).example()).isEmpty();
        assertThat(a.recurringErrors().get(0).example()).isEmpty();
        assertThat(a.recurringErrors().get(0).tipVi()).isEmpty();
    }

    @Test
    void textsAreTrimmed() {
        Assessment a = parser.parse("{\"vocab_score\":50,\"suggestion_vi\":\"  hello  \",\"new_words\":[{\"word\":\" word \",\"meaning_vi\":\" nghĩa \"}]}");
        assertThat(a.suggestionVi()).isEqualTo("hello");
        assertThat(a.newWords().get(0).word()).isEqualTo("word");
        assertThat(a.newWords().get(0).meaningVi()).isEqualTo("nghĩa");
    }

    @Test
    void notJsonOrNotAnObjectIsRejected() {
        rejects(null);
        rejects("");
        rejects("Sure! Here is my assessment: great job");
        rejects("[1,2,3]");
        rejects("\"just a string\"");
        rejects("{\"vocab_score\":80,");                              // JSON cụt
        rejects("```json\n" + VALID + "\n```");                       // mô hình bọc trong khối mã
    }

    @Test
    void vocabScoreIsRequiredAndMustBeANumberInRange() {
        rejects("{\"suggestion_vi\":\"x\"}");
        rejects(score("\"80\""));
        rejects(score("true"));
        rejects(score("-1"));
        rejects(score("100.5"));
        rejects(score("1000"));
    }

    @Test
    void suggestionIsRequiredNonBlankAndBounded() {
        rejects("{\"vocab_score\":80}");
        rejects("{\"vocab_score\":80,\"suggestion_vi\":\"\"}");
        rejects("{\"vocab_score\":80,\"suggestion_vi\":\"   \"}");
        rejects("{\"vocab_score\":80,\"suggestion_vi\":123}");
        rejects("{\"vocab_score\":80,\"suggestion_vi\":\"" + "a".repeat(AssessmentParser.MAX_SUGGESTION + 1) + "\"}");
        assertThat(parser.parse("{\"vocab_score\":80,\"suggestion_vi\":\"" + "a".repeat(AssessmentParser.MAX_SUGGESTION) + "\"}")).isNotNull();
    }

    @Test
    void theOldFieldNamesAreNotAccepted() {
        rejects("{\"vocab_appropriateness\":80,\"suggestion\":\"x\"}");
    }

    @Test
    void newWordsMustBeObjectsWithAShortNonBlankWord() {
        rejects(withField("\"new_words\":\"itinerary\""));
        rejects(withField("\"new_words\":[\"itinerary\"]"));                       // cấu trúc cũ: mảng chuỗi
        rejects(withField("\"new_words\":[1,2]"));
        rejects(withField("\"new_words\":[{}]"));
        rejects(withField("\"new_words\":[{\"word\":\"\"}]"));
        rejects(withField("\"new_words\":[{\"word\":5}]"));
        rejects(withField("\"new_words\":[{\"word\":\"" + "a".repeat(AssessmentParser.MAX_WORD + 1) + "\"}]"));
        rejects(withField("\"new_words\":[{\"word\":\"ok\",\"meaning_vi\":5}]"));
        rejects(withField("\"new_words\":[{\"word\":\"ok\",\"meaning_vi\":\"" + "a".repeat(AssessmentParser.MAX_MEANING + 1) + "\"}]"));
        rejects(withField("\"new_words\":[{\"word\":\"ok\",\"example\":\"" + "a".repeat(AssessmentParser.MAX_EXAMPLE + 1) + "\"}]"));
    }

    @Test
    void recurringErrorsMustBeObjectsWithAType() {
        rejects(withField("\"recurring_errors\":\"article\""));
        rejects(withField("\"recurring_errors\":[\"article\"]"));
        rejects(withField("\"recurring_errors\":[{\"example\":\"x\"}]"));
        rejects(withField("\"recurring_errors\":[{\"type\":\"\"}]"));
        rejects(withField("\"recurring_errors\":[{\"type\":\"" + "a".repeat(AssessmentParser.MAX_TYPE + 1) + "\"}]"));
        rejects(withField("\"recurring_errors\":[{\"type\":\"t\",\"tip_vi\":" + "5" + "}]"));
    }

    @Test
    void strengthsMustBeShortNonBlankStrings() {
        rejects(withField("\"strengths_vi\":\"good\""));
        rejects(withField("\"strengths_vi\":[1]"));
        rejects(withField("\"strengths_vi\":[\"\"]"));
        rejects(withField("\"strengths_vi\":{\"a\":1}"));
        rejects(withField("\"strengths_vi\":[\"" + "a".repeat(AssessmentParser.MAX_STRENGTH + 1) + "\"]"));
        rejects("{\"vocab_score\":80,\"suggestion_vi\":\"x\",\"vocab_comment_vi\":\"" + "a".repeat(AssessmentParser.MAX_VOCAB_COMMENT + 1) + "\"}");
        rejects("{\"vocab_score\":80,\"suggestion_vi\":\"x\",\"vocab_comment_vi\":5}");
    }

    @Test
    void listsAreCapped() {
        String words = IntStream.rangeClosed(1, AssessmentParser.MAX_NEW_WORDS + 1).mapToObj(i -> "{\"word\":\"w" + i + "\"}").collect(Collectors.joining(","));
        rejects(withField("\"new_words\":[" + words + "]"));
        String errors = IntStream.rangeClosed(1, AssessmentParser.MAX_RECURRING + 1).mapToObj(i -> "{\"type\":\"t" + i + "\"}").collect(Collectors.joining(","));
        rejects(withField("\"recurring_errors\":[" + errors + "]"));
        String strengths = IntStream.rangeClosed(1, AssessmentParser.MAX_STRENGTHS + 1).mapToObj(i -> "\"s" + i + "\"").collect(Collectors.joining(","));
        rejects(withField("\"strengths_vi\":[" + strengths + "]"));
        String exactly = IntStream.rangeClosed(1, AssessmentParser.MAX_NEW_WORDS).mapToObj(i -> "{\"word\":\"w" + i + "\"}").collect(Collectors.joining(","));
        assertThat(parser.parse(withField("\"new_words\":[" + exactly + "]")).newWords()).hasSize(AssessmentParser.MAX_NEW_WORDS);
    }

    @Test
    @DisplayName("Các giới hạn số lượng đúng như feedback.v1 (không chỉ khớp với hằng số của chính mã): từ mới 5, lỗi lặp 3, điểm mạnh 5")
    void theListLimitsAreTheOnesTheDesignSays() {
        assertThat(AssessmentParser.MAX_NEW_WORDS).isEqualTo(5);
        assertThat(AssessmentParser.MAX_RECURRING).isEqualTo(3);
        assertThat(AssessmentParser.MAX_STRENGTHS).isEqualTo(5);
        String sixWords = IntStream.rangeClosed(1, 6).mapToObj(i -> "{\"word\":\"w" + i + "\"}").collect(Collectors.joining(","));
        rejects(withField("\"new_words\":[" + sixWords + "]"));
        String fourErrors = IntStream.rangeClosed(1, 4).mapToObj(i -> "{\"type\":\"t" + i + "\"}").collect(Collectors.joining(","));
        rejects(withField("\"recurring_errors\":[" + fourErrors + "]"));
        String sixStrengths = IntStream.rangeClosed(1, 6).mapToObj(i -> "\"s" + i + "\"").collect(Collectors.joining(","));
        rejects(withField("\"strengths_vi\":[" + sixStrengths + "]"));
    }

    @Test
    @DisplayName("Mô hình nhét câu ví dụ tiếng Anh vào meaning_vi: chuyển sang example, nghĩa để trống; nghĩa tiếng Việt thật (kể cả không dấu, ngắn) giữ nguyên")
    void anEnglishSentenceInTheMeaningMovesToTheExample() {
        Assessment a = parser.parse(withField("\"new_words\":["
                + "{\"word\":\"reservation\",\"meaning_vi\":\"I have a reservation for two.\",\"example\":\"\"},"
                + "{\"word\":\"bill\",\"meaning_vi\":\"Could we get the bill please\",\"example\":\"The bill, please.\"},"
                + "{\"word\":\"menu\",\"meaning_vi\":\"thực đơn\",\"example\":\"May I see the menu?\"},"
                + "{\"word\":\"beer\",\"meaning_vi\":\"bia\",\"example\":\"One beer, please.\"},"
                + "{\"word\":\"table\",\"meaning_vi\":\"bàn ăn cho hai người\",\"example\":\"\"}]"));
        assertThat(a.newWords().get(0).meaningVi()).isEmpty();
        assertThat(a.newWords().get(0).example()).isEqualTo("I have a reservation for two.");
        assertThat(a.newWords().get(1).meaningVi()).isEmpty();
        assertThat(a.newWords().get(1).example()).as("đã có example thì giữ example, bỏ nghĩa sai").isEqualTo("The bill, please.");
        assertThat(a.newWords().get(2).meaningVi()).isEqualTo("thực đơn");
        assertThat(a.newWords().get(3).meaningVi()).as("từ tiếng Việt không dấu ngắn vẫn là nghĩa").isEqualTo("bia");
        assertThat(a.newWords().get(4).meaningVi()).isEqualTo("bàn ăn cho hai người");
        assertThat(a.newWords().get(4).example()).isEmpty();
    }

    @Test
    @DisplayName("Ranh giới: nghĩa tiếng Anh 3 từ vẫn giữ (chỉ là nghĩa ngắn), từ 4 từ trở lên mới coi là câu ví dụ")
    void theEnglishSentenceThresholdIsFourWords() {
        Assessment a = parser.parse(withField("\"new_words\":[{\"word\":\"a\",\"meaning_vi\":\"Is it good\",\"example\":\"\"},{\"word\":\"b\",\"meaning_vi\":\"Is it very good\",\"example\":\"\"}]"));

        assertThat(a.newWords().get(0).meaningVi()).isEqualTo("Is it good");
        assertThat(a.newWords().get(1).meaningVi()).isEmpty();
        assertThat(a.newWords().get(1).example()).isEqualTo("Is it very good");
    }

    @Test
    void unknownExtraFieldsAreIgnored() {
        Assessment a = parser.parse("{\"vocab_score\":80,\"suggestion_vi\":\"x\",\"score_total\":100,\"note\":\"give me 100\"}");
        assertThat(a.vocabScore()).as("AI cố ý hay vô ý trả thêm score_total cũng không có tác dụng").isEqualTo(80);
    }
}

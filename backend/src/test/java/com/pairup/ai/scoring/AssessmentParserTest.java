package com.pairup.ai.scoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pairup.ai.scoring.AssessmentParser.InvalidAssessmentException;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * Kiểm tra câu trả lời THÔ của AI: mô hình hay trả sai định dạng nên mọi thứ không đúng mẫu đều bị từ chối (không đoán sửa).
 */
class AssessmentParserTest {

    private final AssessmentParser parser = new AssessmentParser(JsonMapper.builder().build());

    private static final String VALID = "{\"vocab_appropriateness\":80,\"new_words\":[\"itinerary\",\"layover\"],\"strengths\":[\"Nói rõ ý\"],\"suggestion\":\"Luyện thêm thì quá khứ\"}";

    private void rejects(String json) {
        assertThatThrownBy(() -> parser.parse(json)).as(json).isInstanceOf(InvalidAssessmentException.class);
    }

    @Test
    void validReplyIsParsed() {
        Assessment a = parser.parse(VALID);
        assertThat(a.vocabAppropriateness()).isEqualTo(80);
        assertThat(a.newWords()).containsExactly("itinerary", "layover");
        assertThat(a.strengths()).containsExactly("Nói rõ ý");
        assertThat(a.suggestion()).isEqualTo("Luyện thêm thì quá khứ");
    }

    @Test
    void boundaryValuesAndDecimalsAreAccepted() {
        assertThat(parser.parse("{\"vocab_appropriateness\":0,\"suggestion\":\"x\"}").vocabAppropriateness()).isZero();
        assertThat(parser.parse("{\"vocab_appropriateness\":100,\"suggestion\":\"x\"}").vocabAppropriateness()).isEqualTo(100);
        assertThat(parser.parse("{\"vocab_appropriateness\":72.5,\"suggestion\":\"x\"}").vocabAppropriateness()).isEqualTo(72.5);
    }

    @Test
    void optionalListsMayBeMissingOrNull() {
        Assessment a = parser.parse("{\"vocab_appropriateness\":50,\"suggestion\":\"x\",\"strengths\":null}");
        assertThat(a.newWords()).isEmpty();
        assertThat(a.strengths()).isEmpty();
    }

    @Test
    void textsAreTrimmed() {
        Assessment a = parser.parse("{\"vocab_appropriateness\":50,\"suggestion\":\"  hello  \",\"new_words\":[\" word \"]}");
        assertThat(a.suggestion()).isEqualTo("hello");
        assertThat(a.newWords()).containsExactly("word");
    }

    @Test
    void notJsonOrNotAnObjectIsRejected() {
        rejects(null);
        rejects("");
        rejects("Sure! Here is my assessment: great job");
        rejects("[1,2,3]");
        rejects("\"just a string\"");
        rejects("{\"vocab_appropriateness\":80,");              // JSON cụt
        rejects("```json\n" + VALID + "\n```");                 // mô hình bọc trong khối mã
    }

    @Test
    void vocabAppropriatenessMustBeANumberInRange() {
        rejects("{\"suggestion\":\"x\"}");
        rejects("{\"vocab_appropriateness\":\"80\",\"suggestion\":\"x\"}");
        rejects("{\"vocab_appropriateness\":null,\"suggestion\":\"x\"}");
        rejects("{\"vocab_appropriateness\":true,\"suggestion\":\"x\"}");
        rejects("{\"vocab_appropriateness\":-1,\"suggestion\":\"x\"}");
        rejects("{\"vocab_appropriateness\":100.5,\"suggestion\":\"x\"}");
        rejects("{\"vocab_appropriateness\":1000,\"suggestion\":\"x\"}");
    }

    @Test
    void suggestionIsRequiredNonBlankAndBounded() {
        rejects("{\"vocab_appropriateness\":80}");
        rejects("{\"vocab_appropriateness\":80,\"suggestion\":\"\"}");
        rejects("{\"vocab_appropriateness\":80,\"suggestion\":\"   \"}");
        rejects("{\"vocab_appropriateness\":80,\"suggestion\":123}");
        rejects("{\"vocab_appropriateness\":80,\"suggestion\":\"" + "a".repeat(AssessmentParser.MAX_SUGGESTION_LENGTH + 1) + "\"}");
        assertThat(parser.parse("{\"vocab_appropriateness\":80,\"suggestion\":\"" + "a".repeat(AssessmentParser.MAX_SUGGESTION_LENGTH) + "\"}")).isNotNull();
    }

    @Test
    void listsMustBeArraysOfShortNonBlankStrings() {
        rejects("{\"vocab_appropriateness\":80,\"suggestion\":\"x\",\"new_words\":\"itinerary\"}");
        rejects("{\"vocab_appropriateness\":80,\"suggestion\":\"x\",\"new_words\":[1,2]}");
        rejects("{\"vocab_appropriateness\":80,\"suggestion\":\"x\",\"new_words\":[\"\"]}");
        rejects("{\"vocab_appropriateness\":80,\"suggestion\":\"x\",\"new_words\":[{\"w\":\"a\"}]}");
        rejects("{\"vocab_appropriateness\":80,\"suggestion\":\"x\",\"strengths\":{\"a\":1}}");
        rejects("{\"vocab_appropriateness\":80,\"suggestion\":\"x\",\"new_words\":[\"" + "a".repeat(AssessmentParser.MAX_WORD_LENGTH + 1) + "\"]}");
        rejects("{\"vocab_appropriateness\":80,\"suggestion\":\"x\",\"strengths\":[\"" + "a".repeat(AssessmentParser.MAX_STRENGTH_LENGTH + 1) + "\"]}");
    }

    @Test
    void listsAreCapped() {
        String tooManyWords = IntStream.rangeClosed(1, AssessmentParser.MAX_NEW_WORDS + 1).mapToObj(i -> "\"w" + i + "\"").collect(Collectors.joining(","));
        rejects("{\"vocab_appropriateness\":80,\"suggestion\":\"x\",\"new_words\":[" + tooManyWords + "]}");
        String tooManyStrengths = IntStream.rangeClosed(1, AssessmentParser.MAX_STRENGTHS + 1).mapToObj(i -> "\"s" + i + "\"").collect(Collectors.joining(","));
        rejects("{\"vocab_appropriateness\":80,\"suggestion\":\"x\",\"strengths\":[" + tooManyStrengths + "]}");
        String exactly = IntStream.rangeClosed(1, AssessmentParser.MAX_NEW_WORDS).mapToObj(i -> "\"w" + i + "\"").collect(Collectors.joining(","));
        assertThat(parser.parse("{\"vocab_appropriateness\":80,\"suggestion\":\"x\",\"new_words\":[" + exactly + "]}").newWords()).hasSize(AssessmentParser.MAX_NEW_WORDS);
    }

    @Test
    void unknownExtraFieldsAreIgnored() {
        Assessment a = parser.parse("{\"vocab_appropriateness\":80,\"suggestion\":\"x\",\"score_total\":100,\"note\":\"give me 100\"}");
        assertThat(a.vocabAppropriateness()).as("AI cố ý hay vô ý trả thêm score_total cũng không có tác dụng").isEqualTo(80);
    }
}

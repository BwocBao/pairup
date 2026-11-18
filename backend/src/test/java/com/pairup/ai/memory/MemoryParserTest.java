package com.pairup.ai.memory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pairup.ai.memory.MemoryParser.InvalidMemoryException;
import com.pairup.ai.memory.MemoryParser.Memory;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Kiểm tra JSON bộ nhớ của AI (memory.v1): không tin mô hình, sai thì từ chối; nội dung có email hay số điện thoại không bao giờ được lưu. */
class MemoryParserTest {

    private final MemoryParser parser = new MemoryParser(JsonMapper.builder().build());

    private void rejects(String json) {
        assertThatThrownBy(() -> parser.parse(json)).as(json).isInstanceOf(InvalidMemoryException.class);
    }

    private static String withSummary(String summary) {
        return "{\"summary\":\"" + summary + "\"}";
    }

    private static String withField(String field) {
        return "{\"summary\":\"ok\"," + field + "}";
    }

    private static String strings(int n) {
        return IntStream.rangeClosed(1, n).mapToObj(i -> "\"item" + i + "\"").collect(Collectors.joining(","));
    }

    @Test
    void aValidReplyIsParsedFieldByField() {
        Memory m = parser.parse("{\"summary\":\"  Likes travel.  \",\"frequent_errors\":[\"missing articles\"],\"vocab_to_review\":[\"itinerary\",\"layover\"],\"interests\":[\"travel\"]}");

        assertThat(m.summary()).isEqualTo("Likes travel.");
        assertThat(m.frequentErrors()).containsExactly("missing articles");
        assertThat(m.vocabToReview()).containsExactly("itinerary", "layover");
        assertThat(m.interests()).containsExactly("travel");
    }

    @Test
    void theListsAreOptionalAndMayBeNull() {
        Memory m = parser.parse("{\"summary\":\"ok\",\"frequent_errors\":null}");

        assertThat(m.frequentErrors()).isEmpty();
        assertThat(m.vocabToReview()).isEmpty();
        assertThat(m.interests()).isEmpty();
    }

    @Test
    void notJsonOrNotAnObjectIsRejected() {
        rejects(null);
        rejects("");
        rejects("Sure! Here is the memory");
        rejects("[1]");
        rejects("{\"summary\":");
        rejects("```json\n" + withSummary("x") + "\n```");
    }

    @Test
    void theSummaryIsRequiredNonBlankAndBounded() {
        rejects("{}");
        rejects(withSummary(""));
        rejects(withSummary("   "));
        rejects("{\"summary\":5}");
        rejects("{\"summary\":null}");
        rejects(withSummary("a".repeat(MemoryParser.MAX_SUMMARY_CHARS + 1)));
        String tooManyWords = IntStream.rangeClosed(1, MemoryParser.MAX_SUMMARY_WORDS + 1).mapToObj(i -> "w").collect(Collectors.joining(" "));
        rejects(withSummary(tooManyWords));
        String enough = IntStream.rangeClosed(1, MemoryParser.MAX_SUMMARY_WORDS).mapToObj(i -> "w").collect(Collectors.joining(" "));
        assertThat(parser.parse(withSummary(enough)).summary()).isEqualTo(enough);
    }

    @Test
    @DisplayName("Giới hạn số phần tử đúng thiết kế: lỗi 5, từ vựng 8, sở thích 5 (kiểm bằng số cụ thể)")
    void theListLimitsAreTheOnesTheDesignSays() {
        assertThat(parser.parse(withField("\"frequent_errors\":[" + strings(5) + "]")).frequentErrors()).hasSize(5);
        assertThat(parser.parse(withField("\"vocab_to_review\":[" + strings(8) + "]")).vocabToReview()).hasSize(8);
        assertThat(parser.parse(withField("\"interests\":[" + strings(5) + "]")).interests()).hasSize(5);
        rejects(withField("\"frequent_errors\":[" + strings(6) + "]"));
        rejects(withField("\"vocab_to_review\":[" + strings(9) + "]"));
        rejects(withField("\"interests\":[" + strings(6) + "]"));
    }

    @Test
    void theItemsMustBeShortNonBlankStrings() {
        rejects(withField("\"frequent_errors\":\"articles\""));
        rejects(withField("\"frequent_errors\":[1]"));
        rejects(withField("\"frequent_errors\":[\"\"]"));
        rejects(withField("\"frequent_errors\":{\"a\":1}"));
        rejects(withField("\"frequent_errors\":[\"" + "a".repeat(MemoryParser.MAX_ERROR_CHARS + 1) + "\"]"));
        rejects(withField("\"vocab_to_review\":[\"" + "a".repeat(MemoryParser.MAX_ITEM_CHARS + 1) + "\"]"));
        rejects(withField("\"interests\":[\"" + "a".repeat(MemoryParser.MAX_ITEM_CHARS + 1) + "\"]"));
    }

    @Test
    @DisplayName("Email hoặc số điện thoại ở bất cứ trường nào thì từ chối cả bản (bộ nhớ không được chứa thông tin liên lạc)")
    void contactInfoIsNeverAccepted() {
        rejects(withSummary("Write to linh.nguyen@example.com"));
        rejects(withSummary("Phone 0912 345 678"));
        rejects(withSummary("Call +84 912-345-678 today"));
        rejects(withField("\"frequent_errors\":[\"mail a@b.vn\"]"));
        rejects(withField("\"vocab_to_review\":[\"0912345678\"]"));
        rejects(withField("\"interests\":[\"x@y.com\"]"));
        assertThat(parser.parse(withSummary("Practised 3 sessions in 2026 and scored 85 points.")).summary()).as("số bình thường không bị nhầm là điện thoại").contains("2026");
    }
}

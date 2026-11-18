package com.pairup.ai.hint;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pairup.ai.dto.HintSuggestion;
import com.pairup.ai.hint.HintParser.InvalidHintException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Kiểm tra JSON gợi ý của AI (hint.v1): không tin mô hình, sai thì từ chối chứ không đoán sửa. */
class HintParserTest {

    private final HintParser parser = new HintParser(JsonMapper.builder().build());

    private void rejects(String json) {
        assertThatThrownBy(() -> parser.parse(json)).as(json).isInstanceOf(InvalidHintException.class);
    }

    private static String items(String... items) {
        return "{\"suggestions\":[" + String.join(",", items) + "]}";
    }

    @Test
    void aValidReplyIsParsedFieldByField() {
        List<HintSuggestion> r = parser.parse(items("{\"text\":\"  I'd like a coffee. \",\"note_vi\":\" Gọi món \"}", "{\"text\":\"What do you recommend?\"}"));

        assertThat(r).containsExactly(new HintSuggestion("I'd like a coffee.", "Gọi món"), new HintSuggestion("What do you recommend?", null));
    }

    @Test
    void notJsonOrNotAnObjectIsRejected() {
        rejects(null);
        rejects("");
        rejects("Here are some ideas: 1. Yes");
        rejects("[1,2]");
        rejects("{\"suggestions\":");
        rejects("```json\n" + items("{\"text\":\"a b c\"}") + "\n```");
    }

    @Test
    @DisplayName("suggestions phải là mảng 1 đến 5 phần tử; thiếu, rỗng, sai kiểu, quá nhiều đều bị từ chối")
    void theListMustHaveOneToFiveItems() {
        rejects("{}");
        rejects("{\"suggestions\":\"yes\"}");
        rejects("{\"suggestions\":[]}");
        rejects(items("1", "2"));
        rejects(items("\"text\""));
        String[] many = new String[6];
        for (int i = 0; i < 6; i++) {
            many[i] = "{\"text\":\"reply " + i + "\"}";
        }
        rejects(items(many));
    }

    @Test
    void textIsRequiredNonBlankAndBounded() {
        rejects(items("{}"));
        rejects(items("{\"text\":\"\"}"));
        rejects(items("{\"text\":\"   \"}"));
        rejects(items("{\"text\":5}"));
        rejects(items("{\"text\":\"" + "a".repeat(HintParser.MAX_TEXT + 1) + "\"}"));
        assertThat(parser.parse(items("{\"text\":\"" + "a".repeat(HintParser.MAX_TEXT) + "\"}"))).hasSize(1);
    }

    @Test
    void theNoteIsOptionalButMustBeAShortString() {
        assertThat(parser.parse(items("{\"text\":\"ok ok\",\"note_vi\":null}")).get(0).noteVi()).isNull();
        assertThat(parser.parse(items("{\"text\":\"ok ok\",\"note_vi\":\"  \"}")).get(0).noteVi()).isNull();
        rejects(items("{\"text\":\"ok ok\",\"note_vi\":5}"));
        rejects(items("{\"text\":\"ok ok\",\"note_vi\":\"" + "a".repeat(HintParser.MAX_NOTE + 1) + "\"}"));
    }

    @Test
    @DisplayName("Chỉ giữ 3 gợi ý đầu và bỏ câu trùng (không phân biệt hoa thường)")
    void onlyTheFirstThreeDistinctSuggestionsAreKept() {
        List<HintSuggestion> r = parser.parse(items("{\"text\":\"Yes please\"}", "{\"text\":\"YES PLEASE\"}", "{\"text\":\"No thanks\"}", "{\"text\":\"Maybe later\"}", "{\"text\":\"Tell me more\"}"));

        assertThat(r).extracting(HintSuggestion::text).containsExactly("Yes please", "No thanks", "Maybe later");
    }

    @Test
    void theLimitsAreTheOnesTheDesignSays() {
        assertThat(HintParser.MAX_SUGGESTIONS).isEqualTo(3);
        assertThat(HintParser.MAX_RETURNED).isEqualTo(5);
    }
}

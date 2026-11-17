package com.pairup.ai.correction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pairup.ai.correction.CorrectionParser.Correction;
import com.pairup.ai.correction.CorrectionParser.InvalidCorrectionException;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Kiểm tra thẻ sửa lỗi THÔ do AI trả về: sai định dạng là từ chối, không đoán sửa. */
class CorrectionParserTest {

    private final CorrectionParser parser = new CorrectionParser(JsonMapper.builder().build());

    private static final String ERROR = "{\"has_error\":true,\"error_count\":2,\"error_type\":\"grammar\",\"corrected\":\"I went home\",\"explanation_vi\":\"Quá khứ của go là went\",\"confidence\":0.85}";

    private void rejects(String json) {
        assertThatThrownBy(() -> parser.parse(json)).as(json).isInstanceOf(InvalidCorrectionException.class);
    }

    @Test
    void aCardWithAnErrorIsParsed() {
        Correction c = parser.parse(ERROR);
        assertThat(c.hasError()).isTrue();
        assertThat(c.errorCount()).isEqualTo(2);
        assertThat(c.errorType()).as("chuẩn hóa chữ in hoa").isEqualTo("GRAMMAR");
        assertThat(c.corrected()).isEqualTo("I went home");
        assertThat(c.explanationVi()).isEqualTo("Quá khứ của go là went");
        assertThat(c.confidence()).isEqualTo(0.85);
    }

    @Test
    void aCardWithoutAnErrorDropsTheErrorFields() {
        Correction c = parser.parse("{\"has_error\":false,\"error_count\":7,\"corrected\":\"ignored\",\"explanation_vi\":\"ignored\",\"confidence\":0.95}");
        assertThat(c.hasError()).isFalse();
        assertThat(c.errorCount()).as("không lỗi thì luôn 0").isZero();
        assertThat(c.corrected()).isNull();
        assertThat(c.explanationVi()).isNull();
    }

    @Test
    void theStoredShapeFollowsTheSpec() {
        assertThat(parser.parse(ERROR).toMap().keySet()).containsExactly("has_error", "error_count", "error_type", "corrected", "explanation_vi", "confidence");
        assertThat(parser.parse(ERROR).toMap()).containsEntry("has_error", true).containsEntry("error_count", 2);
    }

    @Test
    void errorTypeIsOptional() {
        Correction c = parser.parse("{\"has_error\":true,\"error_count\":1,\"corrected\":\"a\",\"explanation_vi\":\"b\",\"confidence\":0.8}");
        assertThat(c.errorType()).isNull();
        assertThat(parser.parse("{\"has_error\":true,\"error_count\":1,\"error_type\":null,\"corrected\":\"a\",\"explanation_vi\":\"b\",\"confidence\":0.8}").errorType()).isNull();
    }

    @Test
    void notJsonOrNotAnObjectIsRejected() {
        rejects(null);
        rejects("");
        rejects("Sure! The sentence has an error.");
        rejects("[true]");
        rejects("{\"has_error\":true,");
        rejects("```json\n" + ERROR + "\n```");
    }

    @Test
    void hasErrorAndConfidenceAreRequiredWithTheRightTypes() {
        rejects("{\"confidence\":0.9}");
        rejects("{\"has_error\":\"true\",\"confidence\":0.9}");
        rejects("{\"has_error\":1,\"confidence\":0.9}");
        rejects("{\"has_error\":false}");
        rejects("{\"has_error\":false,\"confidence\":\"0.9\"}");
        rejects("{\"has_error\":false,\"confidence\":1.1}");
        rejects("{\"has_error\":false,\"confidence\":-0.1}");
    }

    @Test
    void boundaryConfidencesAreAccepted() {
        assertThat(parser.parse("{\"has_error\":false,\"confidence\":0}").confidence()).isZero();
        assertThat(parser.parse("{\"has_error\":false,\"confidence\":1}").confidence()).isEqualTo(1.0);
    }

    @Test
    void anErrorCardNeedsCountCorrectedAndExplanation() {
        rejects("{\"has_error\":true,\"corrected\":\"a\",\"explanation_vi\":\"b\",\"confidence\":0.8}");                                  // thiếu error_count
        rejects("{\"has_error\":true,\"error_count\":0,\"corrected\":\"a\",\"explanation_vi\":\"b\",\"confidence\":0.8}");                // có lỗi mà đếm 0
        rejects("{\"has_error\":true,\"error_count\":21,\"corrected\":\"a\",\"explanation_vi\":\"b\",\"confidence\":0.8}");               // quá nhiều
        rejects("{\"has_error\":true,\"error_count\":1.5,\"corrected\":\"a\",\"explanation_vi\":\"b\",\"confidence\":0.8}");              // không phải số nguyên
        rejects("{\"has_error\":true,\"error_count\":1,\"explanation_vi\":\"b\",\"confidence\":0.8}");                                    // thiếu câu sửa
        rejects("{\"has_error\":true,\"error_count\":1,\"corrected\":\"\",\"explanation_vi\":\"b\",\"confidence\":0.8}");
        rejects("{\"has_error\":true,\"error_count\":1,\"corrected\":\"a\",\"confidence\":0.8}");                                         // thiếu giải thích
        rejects("{\"has_error\":true,\"error_count\":1,\"corrected\":\"a\",\"explanation_vi\":\"  \",\"confidence\":0.8}");
        rejects("{\"has_error\":true,\"error_count\":1,\"corrected\":5,\"explanation_vi\":\"b\",\"confidence\":0.8}");
    }

    @Test
    void lengthsAreBounded() {
        rejects("{\"has_error\":true,\"error_count\":1,\"corrected\":\"" + "a".repeat(CorrectionParser.MAX_CORRECTED + 1) + "\",\"explanation_vi\":\"b\",\"confidence\":0.8}");
        rejects("{\"has_error\":true,\"error_count\":1,\"corrected\":\"a\",\"explanation_vi\":\"" + "b".repeat(CorrectionParser.MAX_EXPLANATION + 1) + "\",\"confidence\":0.8}");
        rejects("{\"has_error\":true,\"error_count\":1,\"error_type\":\"" + "T".repeat(CorrectionParser.MAX_TYPE + 1) + "\",\"corrected\":\"a\",\"explanation_vi\":\"b\",\"confidence\":0.8}");
        rejects("{\"has_error\":true,\"error_count\":1,\"error_type\":5,\"corrected\":\"a\",\"explanation_vi\":\"b\",\"confidence\":0.8}");
        rejects("{\"has_error\":true,\"error_count\":1,\"error_type\":\"\",\"corrected\":\"a\",\"explanation_vi\":\"b\",\"confidence\":0.8}");
        assertThat(parser.parse("{\"has_error\":true,\"error_count\":1,\"corrected\":\"" + "a".repeat(CorrectionParser.MAX_CORRECTED)
                + "\",\"explanation_vi\":\"b\",\"confidence\":0.8}")).isNotNull();
    }

    @Test
    void textsAreTrimmed() {
        Correction c = parser.parse("{\"has_error\":true,\"error_count\":1,\"corrected\":\"  I went  \",\"explanation_vi\":\" ok \",\"confidence\":0.8}");
        assertThat(c.corrected()).isEqualTo("I went");
        assertThat(c.explanationVi()).isEqualTo("ok");
    }
}

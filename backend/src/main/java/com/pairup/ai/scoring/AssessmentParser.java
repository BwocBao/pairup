package com.pairup.ai.scoring;

import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Kiểm tra chuỗi JSON thô AI trả về cho phần nhận xét (đặc tả: "server kiểm tra JSON, đúng kiểu, trong khoảng 0-100 trước khi lưu").
 * Mô hình ngôn ngữ hay trả sai định dạng, nên mọi thứ đều bị nghi ngờ: sai kiểu, thiếu trường bắt buộc, số ngoài 0..100, danh sách quá dài đều bị từ chối
 * (ném {@link InvalidAssessmentException}) chứ không đoán sửa. Worker gọi lại AI một lần; vẫn sai thì buổi ghi "chưa chấm được".
 *
 * Trường bắt buộc: {@code vocab_appropriateness} (số 0..100) và {@code suggestion} (chuỗi không rỗng, tối đa 500 ký tự).
 * {@code new_words} và {@code strengths} có thể thiếu (coi như rỗng) nhưng nếu có thì phải là mảng chuỗi (tối đa 10 và 5 phần tử, mỗi phần tử không quá 40 và 200 ký tự).
 */
@Component
public class AssessmentParser {

    static final int MAX_NEW_WORDS = 10;
    static final int MAX_WORD_LENGTH = 40;
    static final int MAX_STRENGTHS = 5;
    static final int MAX_STRENGTH_LENGTH = 200;
    static final int MAX_SUGGESTION_LENGTH = 500;

    private final JsonMapper json;

    public AssessmentParser(JsonMapper json) {
        this.json = json;
    }

    /** Lỗi định dạng của câu trả lời AI (không phải lỗi hệ thống): worker xử lý riêng, không coi là lỗi tạm thời. */
    public static class InvalidAssessmentException extends RuntimeException {
        public InvalidAssessmentException(String message) {
            super(message);
        }
    }

    public Assessment parse(String text) {
        JsonNode root;
        try {
            root = text == null ? null : json.readTree(text);
        } catch (RuntimeException e) {
            throw new InvalidAssessmentException("Không phải JSON hợp lệ");
        }
        if (root == null || !root.isObject()) {
            throw new InvalidAssessmentException("Phải là một đối tượng JSON");
        }
        JsonNode vocab = root.path("vocab_appropriateness");
        if (!vocab.isNumber()) {
            throw new InvalidAssessmentException("vocab_appropriateness phải là số");
        }
        double v = vocab.asDouble();
        if (Double.isNaN(v) || v < 0 || v > 100) {
            throw new InvalidAssessmentException("vocab_appropriateness phải từ 0 đến 100");
        }
        JsonNode suggestion = root.path("suggestion");
        if (!suggestion.isString() || suggestion.asString().isBlank() || suggestion.asString().length() > MAX_SUGGESTION_LENGTH) {
            throw new InvalidAssessmentException("suggestion phải là chuỗi không rỗng, tối đa " + MAX_SUGGESTION_LENGTH + " ký tự");
        }
        return new Assessment(v, strings(root, "new_words", MAX_NEW_WORDS, MAX_WORD_LENGTH),
                strings(root, "strengths", MAX_STRENGTHS, MAX_STRENGTH_LENGTH), suggestion.asString().trim());
    }

    private static List<String> strings(JsonNode root, String field, int maxItems, int maxLength) {
        JsonNode node = root.path(field);
        if (node.isMissingNode() || node.isNull()) {
            return List.of();
        }
        if (!node.isArray() || node.size() > maxItems) {
            throw new InvalidAssessmentException(field + " phải là mảng chuỗi, tối đa " + maxItems + " phần tử");
        }
        List<String> out = new ArrayList<>();
        for (JsonNode item : node) {
            if (!item.isString() || item.asString().isBlank() || item.asString().length() > maxLength) {
                throw new InvalidAssessmentException("Phần tử của " + field + " phải là chuỗi không rỗng, tối đa " + maxLength + " ký tự");
            }
            out.add(item.asString().trim());
        }
        return out;
    }
}

package com.pairup.ai.correction;

import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Kiểm tra chuỗi JSON thô AI trả về cho thẻ sửa lỗi của một câu (như {@code AssessmentParser}: mô hình hay trả sai định dạng nên không đoán sửa, sai là từ chối).
 *
 * Bắt buộc: {@code has_error} (true hoặc false), {@code confidence} (số 0..1). Khi {@code has_error = true} còn bắt buộc {@code corrected} (câu đã sửa, không rỗng,
 * tối đa 1000 ký tự), {@code explanation_vi} (không rỗng, tối đa 500 ký tự) và {@code error_count} (số nguyên 1..20). {@code error_type} tùy chọn, chuỗi chữ in hoa
 * ngắn (GRAMMAR, VOCAB, WORD_ORDER, SPELLING, OTHER...). Khi {@code has_error = false} các trường lỗi bị bỏ và thẻ lưu là "không có lỗi" ({@code error_count = 0}).
 *
 * Thẻ lưu vào ai_turn.correction theo đúng dạng đặc tả: {@code {has_error, error_count, error_type, corrected, explanation_vi, confidence}}.
 */
@Component
public class CorrectionParser {

    static final int MAX_ERRORS = 20;
    static final int MAX_CORRECTED = 1000;
    static final int MAX_EXPLANATION = 500;
    static final int MAX_TYPE = 30;

    private final JsonMapper json;

    public CorrectionParser(JsonMapper json) {
        this.json = json;
    }

    /** Lỗi định dạng của câu trả lời AI (không phải lỗi hệ thống): worker gọi lại một lần, vẫn sai thì bỏ thẻ. */
    public static class InvalidCorrectionException extends RuntimeException {
        public InvalidCorrectionException(String message) {
            super(message);
        }
    }

    /** Thẻ sửa lỗi đã kiểm tra. Các trường lỗi null khi {@code hasError = false}. */
    public record Correction(boolean hasError, int errorCount, String errorType, String corrected, String explanationVi, double confidence) {

        /** Dạng lưu vào cột jsonb (khóa theo đặc tả). */
        public Map<String, Object> toMap() {
            Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("has_error", hasError);
            m.put("error_count", errorCount);
            m.put("error_type", errorType);
            m.put("corrected", corrected);
            m.put("explanation_vi", explanationVi);
            m.put("confidence", confidence);
            return m;
        }
    }

    public Correction parse(String text) {
        JsonNode root;
        try {
            root = text == null ? null : json.readTree(text);
        } catch (RuntimeException e) {
            throw new InvalidCorrectionException("Không phải JSON hợp lệ");
        }
        if (root == null || !root.isObject()) {
            throw new InvalidCorrectionException("Phải là một đối tượng JSON");
        }
        JsonNode has = root.path("has_error");
        if (!has.isBoolean()) {
            throw new InvalidCorrectionException("has_error phải là true hoặc false");
        }
        JsonNode conf = root.path("confidence");
        if (!conf.isNumber() || Double.isNaN(conf.asDouble()) || conf.asDouble() < 0 || conf.asDouble() > 1) {
            throw new InvalidCorrectionException("confidence phải là số từ 0 đến 1");
        }
        if (!has.asBoolean()) {
            return new Correction(false, 0, null, null, null, conf.asDouble());
        }
        JsonNode count = root.path("error_count");
        if (!count.isInt() || count.asInt() < 1 || count.asInt() > MAX_ERRORS) {
            throw new InvalidCorrectionException("error_count phải là số nguyên từ 1 đến " + MAX_ERRORS + " khi has_error = true");
        }
        String corrected = requiredText(root, "corrected", MAX_CORRECTED);
        String explanation = requiredText(root, "explanation_vi", MAX_EXPLANATION);
        String type = null;
        JsonNode typeNode = root.path("error_type");
        if (!typeNode.isMissingNode() && !typeNode.isNull()) {
            if (!typeNode.isString() || typeNode.asString().isBlank() || typeNode.asString().length() > MAX_TYPE) {
                throw new InvalidCorrectionException("error_type phải là chuỗi không rỗng, tối đa " + MAX_TYPE + " ký tự");
            }
            type = typeNode.asString().trim().toUpperCase(java.util.Locale.ROOT);
        }
        return new Correction(true, count.asInt(), type, corrected, explanation, conf.asDouble());
    }

    private static String requiredText(JsonNode root, String field, int max) {
        JsonNode node = root.path(field);
        if (!node.isString() || node.asString().isBlank() || node.asString().length() > max) {
            throw new InvalidCorrectionException(field + " phải là chuỗi không rỗng, tối đa " + max + " ký tự khi has_error = true");
        }
        return node.asString().trim();
    }
}

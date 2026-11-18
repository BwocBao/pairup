package com.pairup.ai.memory;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Kiểm tra chuỗi JSON thô AI trả về cho bộ nhớ gia sư theo {@code memory.v1}:
 * {@code {"summary": "...", "frequent_errors": [...], "vocab_to_review": [...], "interests": [...]}}. Không đoán sửa: sai thì ném {@link InvalidMemoryException}
 * (worker gọi lại một lần, vẫn sai thì GIỮ NGUYÊN bộ nhớ cũ).
 *
 * <b>Bắt buộc:</b> {@code summary} (chuỗi không rỗng, tối đa {@value #MAX_SUMMARY_WORDS} từ và {@value #MAX_SUMMARY_CHARS} ký tự; lời dặn xin dưới 120 từ, chừa dung sai).
 * <b>Tùy chọn</b> (thiếu hoặc null thì rỗng; có thì phải đúng kiểu): {@code frequent_errors} (tối đa 5 chuỗi), {@code vocab_to_review} (tối đa 8), {@code interests} (tối đa 5).
 *
 * <b>Lớp bảo vệ thứ hai cho quyền riêng tư:</b> lời dặn đã cấm lưu thông tin cá nhân, nhưng không tin mô hình tuyệt đối: nội dung có dạng địa chỉ email hoặc số điện thoại
 * bị từ chối cả bản.
 */
@Component
public class MemoryParser {

    public static final int MAX_SUMMARY_WORDS = 150;
    public static final int MAX_SUMMARY_CHARS = 1200;
    static final int MAX_ERRORS = 5;
    static final int MAX_VOCAB = 8;
    static final int MAX_INTERESTS = 5;
    static final int MAX_ERROR_CHARS = 200;
    static final int MAX_ITEM_CHARS = 80;

    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.-]+");
    private static final Pattern PHONE = Pattern.compile("\\+?\\d[\\d\\s().-]{7,}\\d");

    /** Bộ nhớ đã kiểm tra. */
    public record Memory(String summary, List<String> frequentErrors, List<String> vocabToReview, List<String> interests) {
    }

    /** Lỗi định dạng hoặc nội dung của câu trả lời AI (không phải lỗi hệ thống). */
    public static class InvalidMemoryException extends RuntimeException {
        public InvalidMemoryException(String message) {
            super(message);
        }
    }

    private final JsonMapper json;

    public MemoryParser(JsonMapper json) {
        this.json = json;
    }

    public Memory parse(String text) {
        JsonNode root;
        try {
            root = text == null ? null : json.readTree(text);
        } catch (RuntimeException e) {
            throw new InvalidMemoryException("Không phải JSON hợp lệ");
        }
        if (root == null || !root.isObject()) {
            throw new InvalidMemoryException("Phải là một đối tượng JSON");
        }
        JsonNode s = root.path("summary");
        if (!s.isString() || s.asString().isBlank() || s.asString().length() > MAX_SUMMARY_CHARS || s.asString().trim().split("\\s+").length > MAX_SUMMARY_WORDS) {
            throw new InvalidMemoryException("summary phải là chuỗi không rỗng, tối đa " + MAX_SUMMARY_WORDS + " từ và " + MAX_SUMMARY_CHARS + " ký tự");
        }
        String summary = s.asString().trim();
        noContactInfo(summary);
        return new Memory(summary, strings(root, "frequent_errors", MAX_ERRORS, MAX_ERROR_CHARS), strings(root, "vocab_to_review", MAX_VOCAB, MAX_ITEM_CHARS),
                strings(root, "interests", MAX_INTERESTS, MAX_ITEM_CHARS));
    }

    private static List<String> strings(JsonNode root, String field, int maxItems, int maxChars) {
        JsonNode node = root.path(field);
        if (node.isMissingNode() || node.isNull()) {
            return List.of();
        }
        if (!node.isArray() || node.size() > maxItems) {
            throw new InvalidMemoryException(field + " phải là mảng chuỗi, tối đa " + maxItems + " phần tử");
        }
        List<String> out = new ArrayList<>();
        for (JsonNode item : node) {
            if (!item.isString() || item.asString().isBlank() || item.asString().length() > maxChars) {
                throw new InvalidMemoryException("Phần tử của " + field + " phải là chuỗi không rỗng, tối đa " + maxChars + " ký tự");
            }
            String value = item.asString().trim();
            noContactInfo(value);
            out.add(value);
        }
        return out;
    }

    private static void noContactInfo(String value) {
        if (EMAIL.matcher(value).find() || PHONE.matcher(value).find()) {
            throw new InvalidMemoryException("Bộ nhớ chứa địa chỉ email hoặc số điện thoại, không được lưu");
        }
    }
}

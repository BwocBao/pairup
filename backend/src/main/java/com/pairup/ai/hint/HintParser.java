package com.pairup.ai.hint;

import com.pairup.ai.dto.HintSuggestion;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Kiểm tra chuỗi JSON thô AI trả về cho gợi ý theo {@code hint.v1}: {@code {"suggestions": [{"text": "...", "note_vi": "..."}]}}. Không đoán sửa: sai định dạng thì ném
 * {@link InvalidHintException} (service thử lại một lần rồi dùng mẫu câu của kịch bản). Chấp nhận 1 đến {@value #MAX_RETURNED} gợi ý, giữ tối đa {@value #MAX_SUGGESTIONS} câu đầu,
 * bỏ câu trùng (không phân biệt hoa thường). {@code text} bắt buộc (không rỗng, tối đa {@value #MAX_TEXT} ký tự); {@code note_vi} tùy chọn (tối đa {@value #MAX_NOTE} ký tự).
 */
@Component
public class HintParser {

    public static final int MAX_SUGGESTIONS = 3;
    static final int MAX_RETURNED = 5;
    static final int MAX_TEXT = 200;
    static final int MAX_NOTE = 120;

    private final JsonMapper json;

    public HintParser(JsonMapper json) {
        this.json = json;
    }

    /** Lỗi định dạng của câu trả lời AI (không phải lỗi hệ thống). */
    public static class InvalidHintException extends RuntimeException {
        public InvalidHintException(String message) {
            super(message);
        }
    }

    public List<HintSuggestion> parse(String text) {
        JsonNode root;
        try {
            root = text == null ? null : json.readTree(text);
        } catch (RuntimeException e) {
            throw new InvalidHintException("Không phải JSON hợp lệ");
        }
        if (root == null || !root.isObject()) {
            throw new InvalidHintException("Phải là một đối tượng JSON");
        }
        JsonNode list = root.path("suggestions");
        if (!list.isArray() || list.isEmpty() || list.size() > MAX_RETURNED) {
            throw new InvalidHintException("suggestions phải là mảng 1 đến " + MAX_RETURNED + " phần tử");
        }
        List<HintSuggestion> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonNode item : list) {
            if (!item.isObject()) {
                throw new InvalidHintException("Phần tử của suggestions phải là đối tượng");
            }
            JsonNode t = item.path("text");
            if (!t.isString() || t.asString().isBlank() || t.asString().length() > MAX_TEXT) {
                throw new InvalidHintException("text phải là chuỗi không rỗng, tối đa " + MAX_TEXT + " ký tự");
            }
            JsonNode n = item.path("note_vi");
            String note = null;
            if (!n.isMissingNode() && !n.isNull()) {
                if (!n.isString() || n.asString().length() > MAX_NOTE) {
                    throw new InvalidHintException("note_vi phải là chuỗi, tối đa " + MAX_NOTE + " ký tự");
                }
                note = n.asString().isBlank() ? null : n.asString().trim();
            }
            String clean = t.asString().trim();
            if (seen.add(clean.toLowerCase(Locale.ROOT)) && out.size() < MAX_SUGGESTIONS) {
                out.add(new HintSuggestion(clean, note));
            }
        }
        return out;
    }
}

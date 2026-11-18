package com.pairup.ai.scoring;

import com.pairup.ai.scoring.Assessment.NewWord;
import com.pairup.ai.scoring.Assessment.RecurringError;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Kiểm tra chuỗi JSON thô AI trả về cho nhận xét cuối buổi theo {@code feedback.v1} (đặc tả: "server kiểm tra JSON, đúng kiểu, trong khoảng 0-100 trước khi lưu").
 * Mô hình ngôn ngữ hay trả sai định dạng, nên mọi thứ đều bị nghi ngờ: sai kiểu, thiếu trường bắt buộc, điểm ngoài 0..100, danh sách quá dài đều bị từ chối
 * (ném {@link InvalidAssessmentException}) chứ không đoán sửa. Worker gọi lại AI một lần; vẫn sai thì buổi ghi "chưa chấm được".
 *
 * <b>Bắt buộc:</b> {@code vocab_score} phải CÓ MẶT: số 0..100, hoặc {@code null} (AI cho rằng buổi quá ít nội dung, buổi không có điểm; vắng hẳn trường này là sai) và {@code suggestion_vi} (chuỗi không rỗng, tối đa 500 ký tự).
 * <b>Tùy chọn</b> (thiếu hoặc null thì coi như rỗng, nhưng nếu có thì phải đúng kiểu): {@code vocab_comment_vi} (chuỗi, tối đa 300), {@code new_words} (tối đa 5 đối tượng
 * {word, meaning_vi, example}; nếu mô hình nhét câu ví dụ tiếng Anh vào meaning_vi thì chuyển sang example), {@code strengths_vi} (tối đa 5 chuỗi), {@code recurring_errors} (tối đa 3 đối tượng {type, example, tip_vi}).
 */
@Component
public class AssessmentParser {

    static final int MAX_NEW_WORDS = 5;
    static final int MAX_WORD = 60;
    static final int MAX_MEANING = 200;
    static final int MAX_EXAMPLE = 300;
    static final int MAX_STRENGTHS = 5;
    static final int MAX_STRENGTH = 300;
    static final int MAX_RECURRING = 3;
    static final int MAX_TYPE = 60;
    static final int MAX_TIP = 300;
    static final int MAX_VOCAB_COMMENT = 300;
    static final int MAX_SUGGESTION = 500;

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
        JsonNode score = root.path("vocab_score");
        Integer vocabScore = null;
        if (score.isNull()) {
            // feedback.v1: null nghĩa là buổi quá ít nội dung để chấm từ vựng; buổi đó không có điểm (worker ghi INSUFFICIENT)
            vocabScore = null;
        } else if (score.isNumber() && !Double.isNaN(score.asDouble()) && score.asDouble() >= 0 && score.asDouble() <= 100) {
            vocabScore = (int) Math.round(score.asDouble());
        } else {
            throw new InvalidAssessmentException("vocab_score phải có mặt, là số từ 0 đến 100 hoặc null");
        }
        String suggestion = requiredText(root, "suggestion_vi", MAX_SUGGESTION);
        String comment = optionalText(root, "vocab_comment_vi", MAX_VOCAB_COMMENT);
        return new Assessment(vocabScore, comment, newWords(root), strings(root, "strengths_vi", MAX_STRENGTHS, MAX_STRENGTH),
                recurringErrors(root), suggestion);
    }

    private static List<NewWord> newWords(JsonNode root) {
        List<NewWord> out = new ArrayList<>();
        for (JsonNode item : objects(root, "new_words", MAX_NEW_WORDS)) {
            String word = requiredText(item, "word", MAX_WORD);
            String meaning = optionalText(item, "meaning_vi", MAX_MEANING);
            String example = optionalText(item, "example", MAX_EXAMPLE);
            if (looksLikeAnEnglishSentence(meaning)) {
                // Lỗi hay gặp của mô hình (thấy ở lần chạy thật): nhét CÂU VÍ DỤ tiếng Anh vào meaning_vi. Nghĩa tiếng Việt không bao giờ là một câu tiếng Anh,
                // nên chuyển sang example (nếu example đang trống) và để trống nghĩa, thay vì hiện câu tiếng Anh ở chỗ nghĩa tiếng Việt.
                if (example.isEmpty()) {
                    example = meaning;
                }
                meaning = "";
            }
            out.add(new NewWord(word, meaning, example));
        }
        return out;
    }

    /** Có chữ cái riêng của tiếng Việt (dấu, đ) thì chắc chắn là tiếng Việt. */
    private static final Pattern VIETNAMESE_LETTER = Pattern.compile("(?iu)[àáạảãâầấậẩẫăằắặẳẵèéẹẻẽêềếệểễìíịỉĩòóọỏõôồốộổỗơờớợởỡùúụủũưừứựửữỳýỵỷỹđ]");

    /** Từ 4 từ trở lên mà không có một chữ cái tiếng Việt nào: là câu tiếng Anh (nghĩa tiếng Việt ngắn gọn không có dấu và dài thế là gần như không có). */
    static boolean looksLikeAnEnglishSentence(String text) {
        return !text.isBlank() && text.trim().split("\\s+").length >= 4 && !VIETNAMESE_LETTER.matcher(text).find();
    }

    private static List<RecurringError> recurringErrors(JsonNode root) {
        List<RecurringError> out = new ArrayList<>();
        for (JsonNode item : objects(root, "recurring_errors", MAX_RECURRING)) {
            out.add(new RecurringError(requiredText(item, "type", MAX_TYPE), optionalText(item, "example", MAX_EXAMPLE), optionalText(item, "tip_vi", MAX_TIP)));
        }
        return out;
    }

    /** Mảng đối tượng tùy chọn: thiếu hoặc null thì rỗng; sai kiểu hoặc quá nhiều phần tử thì từ chối. */
    private static List<JsonNode> objects(JsonNode root, String field, int maxItems) {
        JsonNode node = root.path(field);
        List<JsonNode> out = new ArrayList<>();
        if (node.isMissingNode() || node.isNull()) {
            return out;
        }
        if (!node.isArray() || node.size() > maxItems) {
            throw new InvalidAssessmentException(field + " phải là mảng đối tượng, tối đa " + maxItems + " phần tử");
        }
        for (JsonNode item : node) {
            if (!item.isObject()) {
                throw new InvalidAssessmentException("Phần tử của " + field + " phải là đối tượng");
            }
            out.add(item);
        }
        return out;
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

    private static String requiredText(JsonNode node, String field, int max) {
        JsonNode v = node.path(field);
        if (!v.isString() || v.asString().isBlank() || v.asString().length() > max) {
            throw new InvalidAssessmentException(field + " phải là chuỗi không rỗng, tối đa " + max + " ký tự");
        }
        return v.asString().trim();
    }

    /** Chuỗi tùy chọn: thiếu hoặc null thì rỗng; sai kiểu hoặc quá dài thì từ chối. Chuỗi rỗng là hợp lệ. */
    private static String optionalText(JsonNode node, String field, int max) {
        JsonNode v = node.path(field);
        if (v.isMissingNode() || v.isNull()) {
            return "";
        }
        if (!v.isString() || v.asString().length() > max) {
            throw new InvalidAssessmentException(field + " phải là chuỗi, tối đa " + max + " ký tự");
        }
        return v.asString().trim();
    }
}

package com.pairup.ai.prompt;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * KHO LỜI DẶN CÓ PHIÊN BẢN (đặc tả Module 4 và 8). Nội dung các lời dặn lấy NGUYÊN VĂN từ {@code PairUp-v2-Prompts.md} và nằm ở
 * {@code src/main/resources/ai/prompts/<mã>.txt}: {@code tutor.v1} (gia sư hội thoại), {@code correction.v1} (thẻ sửa lỗi), {@code feedback.v1} (nhận xét cuối buổi và điểm từ vựng), {@code hint.v1} (gợi ý "tôi nên nói gì"), {@code memory.v1} (bộ nhớ gia sư),
 * cùng hai đoạn thay vào biến {@code {{recast_rule}}} của gia sư ({@code recast.immediate}, {@code recast.end}).
 *
 * <b>Sửa nội dung một lời dặn thì tăng phiên bản</b> (đặt file mới {@code tutor.v2.txt}, đổi mã ở {@code PromptCodes}) vì mã được ghi vào
 * ai_turn.prompt_version và ai_feedback.prompt_version để biết lời đáp và điểm đến từ lời dặn nào (và để so sánh hai phiên bản trên bộ đánh giá).
 * Biến dạng {@code {{tên}}} được thay khi dựng lời dặn; còn sót biến chưa thay là LỖI (ném ngay, không gửi lời dặn dở dang cho mô hình).
 */
public class PromptStore {

    /** Mã các lời dặn đang dùng (đổi ở đây khi nâng phiên bản). */
    public static final String TUTOR = "tutor.v1";
    public static final String CORRECTION = "correction.v1";
    public static final String FEEDBACK = "feedback.v1";
    public static final String HINT = "hint.v1";
    public static final String MEMORY = "memory.v1";
    public static final String RECAST_IMMEDIATE = "recast.immediate";
    public static final String RECAST_END = "recast.end";

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{(\\w+)}}");

    private final Map<String, String> prompts = new LinkedHashMap<>();

    public PromptStore() {
        for (String code : new String[] {TUTOR, CORRECTION, FEEDBACK, HINT, MEMORY, RECAST_IMMEDIATE, RECAST_END}) {
            prompts.put(code, read(code));
        }
    }

    private static String read(String code) {
        String path = "/ai/prompts/" + code + ".txt";
        try (InputStream in = PromptStore.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("Thiếu file lời dặn " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n").strip();   // CRLF (Windows) thanh LF de loi dan giong nhau moi may
        } catch (IOException e) {
            throw new IllegalStateException("Không đọc được file lời dặn " + path, e);
        }
    }

    /** Nội dung gốc (còn nguyên các biến) của một lời dặn. */
    public String raw(String code) {
        String text = prompts.get(code);
        if (text == null) {
            throw new IllegalArgumentException("Không có lời dặn " + code);
        }
        return text;
    }

    /** Các biến {@code {{tên}}} xuất hiện trong lời dặn. */
    public java.util.Set<String> placeholders(String code) {
        java.util.Set<String> names = new java.util.TreeSet<>();
        Matcher m = PLACEHOLDER.matcher(raw(code));
        while (m.find()) {
            names.add(m.group(1));
        }
        return names;
    }

    /** Thay mọi biến bằng giá trị trong {@code vars}. Còn biến chưa có giá trị thì ném lỗi. Giá trị null coi là rỗng. */
    public String render(String code, Map<String, String> vars) {
        String text = raw(code);
        for (Map.Entry<String, String> e : vars.entrySet()) {
            text = text.replace("{{" + e.getKey() + "}}", e.getValue() == null ? "" : e.getValue());
        }
        Matcher left = PLACEHOLDER.matcher(text);
        if (left.find()) {
            throw new IllegalStateException("Lời dặn " + code + " còn biến chưa thay: {{" + left.group(1) + "}}");
        }
        return text;
    }
}

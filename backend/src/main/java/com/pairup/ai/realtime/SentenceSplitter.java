package com.pairup.ai.realtime;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Tách lời đáp của gia sư thành từng câu để app đọc và hiện phụ đề dần (sự kiện REPLY_SENTENCE). Câu kết thúc bằng . ! ? hoặc … theo sau là khoảng trắng;
 * dấu câu nằm lại trong câu. Số thập phân (3.5) và viết tắt không có khoảng trắng sau dấu chấm nên không bị tách. Đoạn trống bị bỏ.
 * Lời đáp không có dấu câu nào thì là MỘT câu. Nối lại các câu (cách nhau một dấu cách) cho ra đúng lời đáp gốc đã chuẩn hóa khoảng trắng.
 */
public final class SentenceSplitter {

    private static final Pattern BOUNDARY = Pattern.compile("(?<=[.!?…])\\s+");

    private SentenceSplitter() {
    }

    public static List<String> split(String text) {
        List<String> sentences = new ArrayList<>();
        if (text == null) {
            return sentences;
        }
        for (String part : BOUNDARY.split(text.strip())) {
            String sentence = part.strip();
            if (!sentence.isEmpty()) {
                sentences.add(sentence);
            }
        }
        return sentences;
    }
}

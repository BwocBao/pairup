package com.example.pairup.ai;

import androidx.annotation.NonNull;

import java.util.Locale;

/**
 * Ghép các đoạn transcript của nhiều phiên {@code SpeechRecognizer} thành một câu (hàm thuần, có test
 * {@code TranscriptMergerTest}).
 *
 * <p>Khi nghe kiểu "patient", mỗi phiên nhận dạng chỉ là một đoạn; engine có thể trả lại cả câu đã nói,
 * lặp lại từ ở ranh giới hoặc chỉ trả phần mới. Hàm này ưu tiên giữ nguyên câu cũ, chỉ nối phần thật sự
 * mới để tránh "let me get let me get coffee".</p>
 */
public final class TranscriptMerger {

    /** Chỉ xét tối đa chừng này từ chồng lấn ở ranh giới hai đoạn. */
    private static final int MAX_OVERLAP_WORDS = 8;

    private TranscriptMerger() {
    }

    /** Nối {@code addition} vào sau {@code base}, bỏ phần trùng ở ranh giới. */
    @NonNull
    public static String append(@NonNull String base, @NonNull String addition) {
        String before = normalize(base);
        String after = normalize(addition);
        if (before.isEmpty()) {
            return after;
        }
        if (after.isEmpty()) {
            return before;
        }
        String[] oldWords = before.split(" ");
        String[] newWords = after.split(" ");

        // Engine trả lại cả câu (đoạn mới bao trùm đoạn cũ) -> lấy đoạn mới.
        if (isWordPrefix(oldWords, newWords)) {
            return after;
        }
        // Đoạn mới đã nằm trong câu cũ -> bỏ qua.
        if (isWordSuffix(newWords, oldWords)) {
            return before;
        }
        // Chồng lấn từ ở ranh giới. Một từ trùng chỉ gộp khi câu cũ chưa kết thúc, để không nuốt mất
        // chữ đầu của câu mới ("I like it." + "It is fun.").
        int max = Math.min(Math.min(oldWords.length, newWords.length), MAX_OVERLAP_WORDS);
        for (int overlap = max; overlap >= 1; overlap--) {
            if (overlap == 1 && endsSentence(before)) {
                continue;
            }
            if (sameRange(oldWords, oldWords.length - overlap, newWords, 0, overlap)) {
                return before + " " + join(newWords, overlap, newWords.length);
            }
        }
        // Đoạn mới chỉ là một từ vừa lặp lại (nói lắp / engine lặp) -> bỏ qua.
        if (newWords.length == 1 && sameWord(oldWords[oldWords.length - 1], newWords[0])) {
            return before;
        }
        return before + " " + after;
    }

    @NonNull
    private static String normalize(@NonNull String text) {
        return text.trim().replaceAll("\\s+", " ");
    }

    private static boolean endsSentence(@NonNull String text) {
        for (int i = text.length() - 1; i >= 0; i--) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c)) {
                continue;
            }
            return c == '.' || c == '!' || c == '?';
        }
        return false;
    }

    private static boolean isWordPrefix(@NonNull String[] prefix, @NonNull String[] words) {
        if (prefix.length == 0 || prefix.length > words.length) {
            return false;
        }
        return sameRange(prefix, 0, words, 0, prefix.length);
    }

    private static boolean isWordSuffix(@NonNull String[] suffix, @NonNull String[] words) {
        if (suffix.length == 0 || suffix.length > words.length) {
            return false;
        }
        return sameRange(suffix, 0, words, words.length - suffix.length, suffix.length);
    }

    private static boolean sameRange(@NonNull String[] a, int fromA,
                                     @NonNull String[] b, int fromB, int count) {
        for (int i = 0; i < count; i++) {
            if (!sameWord(a[fromA + i], b[fromB + i])) {
                return false;
            }
        }
        return true;
    }

    /** So sánh không phân biệt hoa thường, bỏ dấu câu ở hai đầu từ. */
    private static boolean sameWord(@NonNull String a, @NonNull String b) {
        return key(a).equals(key(b));
    }

    @NonNull
    private static String key(@NonNull String word) {
        int start = 0;
        int end = word.length();
        while (start < end && !Character.isLetterOrDigit(word.charAt(start))) {
            start++;
        }
        while (end > start && !Character.isLetterOrDigit(word.charAt(end - 1))) {
            end--;
        }
        return word.substring(start, end).toLowerCase(Locale.ROOT);
    }

    @NonNull
    private static String join(@NonNull String[] words, int from, int to) {
        StringBuilder out = new StringBuilder();
        for (int i = from; i < to; i++) {
            if (out.length() > 0) {
                out.append(' ');
            }
            out.append(words[i]);
        }
        return out.toString();
    }
}

package com.example.pairup.ai;

import androidx.annotation.NonNull;

/**
 * Một lỗi ngữ pháp trong câu người học vừa nói.
 *
 * <p>Chỉ hiển thị dạng chữ: câu tiếng Anh đã sửa + giải thích ngắn bằng tiếng Việt.
 * Không đọc phần sửa lỗi bằng TTS, chỉ đọc câu phản hồi của AI.</p>
 */
public final class TutorCorrection {

    private final String original;
    private final String corrected;
    private final String explanation;

    public TutorCorrection(@NonNull String original,
                           @NonNull String corrected,
                           @NonNull String explanation) {
        this.original = original;
        this.corrected = corrected;
        this.explanation = explanation;
    }

    /** Câu người học đã nói. */
    @NonNull
    public String getOriginal() {
        return original;
    }

    /** Câu tiếng Anh đã sửa. */
    @NonNull
    public String getCorrected() {
        return corrected;
    }

    /** Giải thích ngắn bằng tiếng Việt. */
    @NonNull
    public String getExplanation() {
        return explanation;
    }
}

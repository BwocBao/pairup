package com.example.pairup.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** Kết quả một lượt do gia sư AI trả về: lỗi cần sửa (nếu có) + câu AI nói tiếp. */
public final class TutorReply {

    private final TutorCorrection correction;
    private final String reply;

    public TutorReply(@Nullable TutorCorrection correction, @NonNull String reply) {
        this.correction = correction;
        this.reply = reply;
    }

    @Nullable
    public TutorCorrection getCorrection() {
        return correction;
    }

    /** Câu AI nói tiếp theo, cũng là câu được đọc bằng TTS. */
    @NonNull
    public String getReply() {
        return reply;
    }
}

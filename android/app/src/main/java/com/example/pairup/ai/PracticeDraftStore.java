package com.example.pairup.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** Giữ buổi luyện bị bỏ dở gần nhất trong bộ nhớ (chưa có backend). */
public final class PracticeDraftStore {

    private static volatile PracticeDraft draft;

    private PracticeDraftStore() {
    }

    public static void save(@NonNull PracticeDraft value) {
        draft = value;
    }

    @Nullable
    public static PracticeDraft get() {
        return draft;
    }

    /**
     * Buổi bị bỏ dở nếu có; nếu chưa có thì trả về buổi mẫu và ghi luôn vào bộ nhớ để
     * "Tiếp tục" mở lại được đúng buổi mẫu đó.
     */
    @NonNull
    public static PracticeDraft getOrDefault() {
        PracticeDraft current = draft;
        if (current == null) {
            current = PracticeDraft.sample();
            draft = current;
        }
        return current;
    }

    public static void clear() {
        draft = null;
    }

    /** Chỉ xoá khi buổi bị bỏ dở đang thuộc đúng chủ đề sắp luyện lại. */
    public static void clearForTopic(@NonNull String topicId) {
        PracticeDraft current = draft;
        if (current != null && current.getTopicId().equals(topicId)) {
            draft = null;
        }
    }
}

package com.example.pairup.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Kho kết quả luyện tạm thời trong bộ nhớ máy.
 *
 * <p>Chưa có backend nên kết quả chỉ sống trong phiên chạy app; đủ để màn kết quả và nút
 * "Luyện lại" hoạt động. Khi có API, thay phần thân bằng lời gọi mạng, giữ nguyên chữ ký.</p>
 */
public final class PracticeStore {

    private static final Map<String, PracticeResult> RESULTS = new LinkedHashMap<>();
    private static PracticeResult lastResult;

    private PracticeStore() {
    }

    public static void save(@NonNull PracticeResult result) {
        RESULTS.put(result.getTopicId(), result);
        lastResult = result;
    }

    @Nullable
    public static PracticeResult last() {
        return lastResult;
    }

    @Nullable
    public static PracticeResult find(@Nullable String topicId) {
        if (topicId == null) {
            return null;
        }
        return RESULTS.get(topicId);
    }
}

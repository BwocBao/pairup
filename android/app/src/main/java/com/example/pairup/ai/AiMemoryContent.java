package com.example.pairup.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.network.ApiModels.AiMemory;

import java.util.ArrayList;
import java.util.List;

/**
 * Nội dung màn "AI nhớ gì về bạn" (hàm thuần, có test {@code AiMemoryContentTest}). {@code summary} là ghi chú TIẾNG ANH của gia sư; các danh sách có thể chứa
 * dòng rỗng hoặc null (bỏ đi).
 */
public final class AiMemoryContent {

    private AiMemoryContent() {
    }

    /** Chưa có gì để hiện: không có ghi chú và cả ba danh sách đều rỗng. */
    public static boolean isEmpty(@Nullable AiMemory memory) {
        if (memory == null) {
            return true;
        }
        return summaryOf(memory).isEmpty() && clean(memory.frequentErrors).isEmpty()
                && clean(memory.vocabToReview).isEmpty() && clean(memory.interests).isEmpty();
    }

    /** Ghi chú đã bỏ khoảng trắng thừa; rỗng nếu chưa có. */
    @NonNull
    public static String summaryOf(@Nullable AiMemory memory) {
        return memory == null || memory.summary == null ? "" : memory.summary.trim();
    }

    /** Danh sách đã bỏ dòng null hoặc rỗng, mỗi dòng bỏ khoảng trắng hai đầu. */
    @NonNull
    public static List<String> clean(@Nullable List<String> items) {
        List<String> out = new ArrayList<>();
        if (items != null) {
            for (String item : items) {
                if (item != null && !item.trim().isEmpty()) {
                    out.add(item.trim());
                }
            }
        }
        return out;
    }
}

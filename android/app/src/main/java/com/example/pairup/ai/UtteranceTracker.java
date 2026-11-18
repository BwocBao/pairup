package com.example.pairup.ai;

import androidx.annotation.NonNull;

import java.util.HashSet;
import java.util.Set;

/**
 * Theo dõi các câu đang nằm trong hàng đợi đọc (TextToSpeech) để biết KHI NÀO HÀNG ĐỢI TRỐNG (hàm thuần, có test {@code UtteranceTrackerTest}).
 *
 * <p>Gia sư đáp từng câu: câu đầu thay hàng đợi cũ (flush), các câu sau nối thêm. Hiệu ứng "đang nói" chỉ tắt khi câu cuối đọc xong, không phải
 * mỗi câu. Câu bị flush báo "stop" muộn: chúng không còn trong tập nên không làm tắt hiệu ứng của hàng đợi mới.</p>
 */
public final class UtteranceTracker {

    private final Set<String> active = new HashSet<>();

    /** Thêm câu vào hàng đợi. {@code flush} thì bỏ hết các câu cũ. Trả true nếu hàng đợi vừa chuyển từ trống sang có việc. */
    public synchronized boolean begin(@NonNull String id, boolean flush) {
        boolean wasEmpty = active.isEmpty();
        if (flush) {
            active.clear();
        }
        active.add(id);
        return wasEmpty || flush;
    }

    /** Một câu đọc xong, lỗi hoặc bị dừng. Trả true nếu đó là câu cuối của hàng đợi (hết việc). */
    public synchronized boolean finish(@NonNull String id) {
        return active.remove(id) && active.isEmpty();
    }

    /** Dừng hết. Trả true nếu trước đó có việc. */
    public synchronized boolean clear() {
        boolean had = !active.isEmpty();
        active.clear();
        return had;
    }

    public synchronized boolean isEmpty() {
        return active.isEmpty();
    }
}

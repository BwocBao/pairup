package com.example.pairup.ai;

import androidx.annotation.NonNull;

/**
 * Đo thời gian NÓI của một câu (hàm thuần, có test {@code SpeechTimerTest}). Dùng cho điểm lưu loát và số phút luyện.
 *
 * <p>Bắt đầu: lúc chữ đầu tiên hiện ra. Kết thúc: lần CUỐI chữ còn thay đổi. Nhờ vậy khoảng im lặng chờ máy chốt câu và thời gian người học
 * đọc lại rồi mới bấm xác nhận không bị tính vào. Đây là ước lượng, vì bộ nhận dạng của máy không cho biết chính xác lúc phát âm.</p>
 */
public final class SpeechTimer {

    /** Máy không trả chữ tạm nào: không đo được, coi như câu ngắn 2 giây. */
    static final double NO_PARTIAL_SECONDS = 2d;

    private long firstMs;
    private long lastChangeMs;
    private int changes;
    private String lastText = "";

    /** Gọi khi bắt đầu nghe một câu mới. */
    public void reset() {
        firstMs = 0L;
        lastChangeMs = 0L;
        changes = 0;
        lastText = "";
    }

    /** Một kết quả tạm từ bộ nhận dạng. Chữ không đổi thì không kéo dài thời gian nói. */
    public void onPartial(@NonNull String text, long nowMs) {
        if (text.equals(lastText)) {
            return;
        }
        lastText = text;
        if (changes == 0) {
            firstMs = nowMs;
        }
        lastChangeMs = nowMs;
        changes++;
    }

    /**
     * Số giây nói, tính một lần lúc có kết quả cuối ({@code resultMs}). Máy chỉ trả MỘT chữ tạm thì không biết lúc nói xong,
     * đành lấy đến lúc có kết quả. Ít nhất 1 giây.
     */
    public double seconds(long resultMs) {
        if (changes == 0) {
            return NO_PARTIAL_SECONDS;
        }
        long endMs = changes == 1 ? resultMs : lastChangeMs;
        return Math.max(1d, (endMs - firstMs) / 1000d);
    }
}

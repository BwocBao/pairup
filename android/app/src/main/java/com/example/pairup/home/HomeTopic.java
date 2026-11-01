package com.example.pairup.home;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;

/**
 * Một chủ đề trong "Chủ đề dành cho bạn" - Figma 365:2037.
 *
 * <p>Dùng chung cho dải chủ đề ở tab Trang chủ, gợi ý ở trạng thái "Chưa đạt"
 * và phần xổ chi tiết số phút của gia sư AI.</p>
 */
public final class HomeTopic {

    public enum Level {
        EASY,
        MEDIUM,
        HARD
    }

    private final String name;
    private final String minutesLabel;
    private final Level level;
    private final int imageRes;
    private final int aiMinutes;

    public HomeTopic(@NonNull String name,
                     @NonNull String minutesLabel,
                     @NonNull Level level,
                     @DrawableRes int imageRes,
                     int aiMinutes) {
        this.name = name;
        this.minutesLabel = minutesLabel;
        this.level = level;
        this.imageRes = imageRes;
        this.aiMinutes = aiMinutes;
    }

    @NonNull
    public String getName() {
        return name;
    }

    @NonNull
    public String getMinutesLabel() {
        return minutesLabel;
    }

    @NonNull
    public Level getLevel() {
        return level;
    }

    @DrawableRes
    public int getImageRes() {
        return imageRes;
    }

    /** Số phút đã luyện chủ đề này với gia sư AI hôm nay. */
    public int getAiMinutes() {
        return aiMinutes;
    }
}

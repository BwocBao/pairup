package com.example.pairup.home;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;

/**
 * Một chủ đề trong "Chủ đề dành cho bạn" - Figma 365:2037. Lấy từ server (chủ đề gợi ý theo trình độ và mục tiêu), xem {@code AiScenarios}.
 *
 * <p>Dùng chung cho dải chủ đề ở tab Trang chủ và gợi ý ở trạng thái "Chưa đạt".</p>
 */
public final class HomeTopic {

    public enum Level {
        EASY,
        MEDIUM,
        HARD
    }

    private final String id;
    private final String name;
    private final String minutesLabel;
    private final Level level;
    private final int imageRes;

    public HomeTopic(@NonNull String id,
                     @NonNull String name,
                     @NonNull String minutesLabel,
                     @NonNull Level level,
                     @DrawableRes int imageRes) {
        this.id = id;
        this.name = name;
        this.minutesLabel = minutesLabel;
        this.level = level;
        this.imageRes = imageRes;
    }

    /** Mã chủ đề của server (ví dụ ordering_food), dùng để bắt đầu buổi luyện. */
    @NonNull
    public String getId() {
        return id;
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
}

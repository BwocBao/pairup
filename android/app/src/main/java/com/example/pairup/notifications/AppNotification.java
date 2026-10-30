package com.example.pairup.notifications;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import java.util.List;

/**
 * Một thông báo trong tab Thông báo - Figma 321:1681.
 *
 * <p>Mô hình cố ý để chung chung vì danh sách loại thông báo chưa chốt: mỗi thông báo chỉ gồm
 * người gửi, nội dung, thời gian, avatar, badge và các hành động tuỳ chọn. Khi có backend,
 * dữ liệu này sẽ được ánh xạ từ API thay cho {@link NotificationSampleData}.</p>
 */
public final class AppNotification {

    /** Badge nhỏ ở góc avatar; {@link #NONE} là không có badge. */
    public enum Badge {
        NONE,
        MESSAGE,
        MISSED_CALL
    }

    /** Tiêu đề nhóm ("Hôm nay", "Hôm qua", "Cũ hơn"). */
    @StringRes
    public final int sectionTitleRes;

    /** Tên người gửi, được tô màu nhấn trong nội dung. */
    @NonNull
    public final String actor;

    /** Phần nội dung sau tên người gửi (có thể xuống dòng). */
    @NonNull
    public final String message;

    @NonNull
    public final String time;

    @DrawableRes
    public final int avatarRes;

    @Nullable
    public final String avatarLetter;

    @NonNull
    public final Badge badge;

    /** Hành động tuỳ chọn dưới nội dung; null hoặc rỗng là không có nút. */
    @Nullable
    public final List<NotificationAction> actions;

    /** Thông báo chưa đọc có nền xanh và được giữ lại khi lọc "Chưa đọc". */
    public boolean unread;

    public AppNotification(@StringRes int sectionTitleRes,
                           @NonNull String actor,
                           @NonNull String message,
                           @NonNull String time,
                           @DrawableRes int avatarRes,
                           @Nullable String avatarLetter,
                           @NonNull Badge badge,
                           @Nullable List<NotificationAction> actions,
                           boolean unread) {
        this.sectionTitleRes = sectionTitleRes;
        this.actor = actor;
        this.message = message;
        this.time = time;
        this.avatarRes = avatarRes;
        this.avatarLetter = avatarLetter;
        this.badge = badge;
        this.actions = actions;
        this.unread = unread;
    }
}

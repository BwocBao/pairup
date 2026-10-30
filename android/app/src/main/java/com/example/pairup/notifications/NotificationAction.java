package com.example.pairup.notifications;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

/**
 * Một nút hành động trong thẻ thông báo (ví dụ "Mời luyện lại", "Chấp nhận", "Từ chối").
 *
 * <p>{@link Style} quyết định màu nền/chữ; {@link #iconRes} khác 0 thì hiện icon trước nhãn.</p>
 */
public final class NotificationAction {

    public enum Style {
        INVITE,
        ACCEPT,
        DECLINE
    }

    @NonNull
    public final Style style;

    @StringRes
    public final int labelRes;

    @DrawableRes
    public final int iconRes;

    public NotificationAction(@NonNull Style style, @StringRes int labelRes,
                              @DrawableRes int iconRes) {
        this.style = style;
        this.labelRes = labelRes;
        this.iconRes = iconRes;
    }
}

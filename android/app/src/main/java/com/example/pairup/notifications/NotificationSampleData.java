package com.example.pairup.notifications;

import android.content.Context;

import androidx.annotation.NonNull;

import com.example.pairup.R;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Dữ liệu mẫu của tab Thông báo, dựng theo Figma 321:1681.
 *
 * <p>Các thông báo dưới đây chỉ là minh hoạ, chưa phải danh sách loại thông báo chính thức.
 * TODO: thay bằng dữ liệu từ API thông báo khi backend sẵn sàng.</p>
 */
final class NotificationSampleData {

    private NotificationSampleData() {
    }

    @NonNull
    static List<AppNotification> notifications(@NonNull Context context) {
        List<AppNotification> items = new ArrayList<>();

        items.add(new AppNotification(
                R.string.notification_section_today,
                "Hana",
                context.getString(R.string.notification_sample_message_received),
                context.getString(R.string.notification_sample_time_2m),
                R.drawable.img_profile_avatar,
                null,
                AppNotification.Badge.MESSAGE,
                null,
                true));

        items.add(new AppNotification(
                R.string.notification_section_today,
                "Linh",
                context.getString(R.string.notification_sample_invite_expired),
                context.getString(R.string.notification_sample_time_5m),
                0,
                "L",
                AppNotification.Badge.MISSED_CALL,
                Arrays.asList(new NotificationAction(
                        NotificationAction.Style.INVITE,
                        R.string.notification_action_invite_again,
                        R.drawable.ic_notification_invite)),
                true));

        items.add(new AppNotification(
                R.string.notification_section_yesterday,
                "Khoa",
                context.getString(R.string.notification_sample_message_received),
                context.getString(R.string.notification_sample_time_yesterday),
                0,
                "K",
                AppNotification.Badge.MESSAGE,
                null,
                false));

        items.add(new AppNotification(
                R.string.notification_section_older,
                "Khoa",
                context.getString(R.string.notification_sample_friend_request),
                context.getString(R.string.notification_sample_time_3d),
                0,
                "K",
                AppNotification.Badge.NONE,
                Arrays.asList(
                        new NotificationAction(
                                NotificationAction.Style.ACCEPT,
                                R.string.notification_action_accept,
                                0),
                        new NotificationAction(
                                NotificationAction.Style.DECLINE,
                                R.string.notification_action_decline,
                                0)),
                true));

        return items;
    }
}

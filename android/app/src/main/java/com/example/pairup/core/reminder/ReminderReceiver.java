package com.example.pairup.core.reminder;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.example.pairup.R;
import com.example.pairup.core.SettingsPrefs;
import com.example.pairup.main.MainActivity;
import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Nhận báo thức của {@link ReminderScheduler} và hiện thông báo nhắc; cũng đặt lại mọi báo thức sau khi máy khởi động lại hoặc app được cập nhật
 * (khi đó hệ điều hành xóa hết báo thức).
 */
public final class ReminderReceiver extends BroadcastReceiver {

    static final String CHANNEL_REMINDERS = "reminders";
    private static final String TAG_DAILY = "reminder_daily";
    private static final String TAG_APPOINTMENT = "reminder_appointment";

    /** Hệ điều hành gọi khi báo thức nổ hoặc máy vừa khởi động. Phân theo hành động của Intent. */
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (action == null) {
            return;
        }
        switch (action) {
            case ReminderScheduler.ACTION_DAILY: {      // nhắc luyện mỗi ngày: chỉ hiện nếu cài đặt còn bật, và LUÔN đặt báo thức của lần kế tiếp (báo thức chỉ nổ một lần)
                SharedPreferences prefs = SettingsPrefs.get(context);
                if (prefs.getBoolean(SettingsPrefs.KEY_REMINDER_ENABLED, false)) {
                    showDaily(context);
                }
                ReminderScheduler.scheduleDaily(context);          // đặt lần kế tiếp
                break;
            }
            case ReminderScheduler.ACTION_APPOINTMENT: {      // báo thức hẹn lịch luyện với một bạn: hiện rồi xóa khỏi danh sách đã lưu
                long at = intent.getLongExtra(ReminderScheduler.EXTRA_APPOINTMENT_MILLIS, 0);
                String name = ReminderScheduler.peerNameOf(intent);
                showAppointment(context, at, name == null ? "" : name);
                ReminderScheduler.onAppointmentFired(context, at);
                break;
            }
            case Intent.ACTION_BOOT_COMPLETED:      // máy khởi động lại hoặc app vừa được cập nhật: báo thức đã bị xóa, đặt lại tất cả
            case Intent.ACTION_MY_PACKAGE_REPLACED:
                ReminderScheduler.rescheduleAll(context);
                break;
            default:
                break;
        }
    }

    private static void showDaily(@NonNull Context context) {
        post(context, TAG_DAILY, 1, context.getString(R.string.reminder_daily_title), context.getString(R.string.reminder_daily_text));
    }

    private static void showAppointment(@NonNull Context context, long appointmentMillis, @NonNull String peerName) {
        String who = peerName.isEmpty() ? context.getString(R.string.reminder_unknown_peer) : peerName;
        int left = ReminderPlan.minutesLeft(appointmentMillis, System.currentTimeMillis());
        String time = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(new Date(appointmentMillis));
        String title = left > 0 ? context.getString(R.string.reminder_appointment_title, who) : context.getString(R.string.reminder_appointment_title_now, who);
        String text = left > 0 ? context.getString(R.string.reminder_appointment_text, left, time) : context.getString(R.string.reminder_appointment_text_now);
        post(context, TAG_APPOINTMENT, (int) (appointmentMillis / 60_000L), title, text);
    }

    /** Hiện một thông báo nhắc. Cặp (tag, id) làm khóa: nhắc hằng ngày dùng id cố định (ghi đè nhau), mỗi lịch hẹn một id theo giờ hẹn (không đè nhau). */
    private static void post(@NonNull Context context, @NonNull String tag, int id, @NonNull String title, @NonNull String text) {
        if (!ReminderScheduler.canNotify(context)) {
            return;             // người dùng đã từ chối quyền thông báo (Android 13+): không hiện được
        }
        ensureChannel(context);
        Intent open = new Intent(context, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent content = PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new NotificationCompat.Builder(context, CHANNEL_REMINDERS)
                .setSmallIcon(R.drawable.ic_stat_pairup)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(content)
                .build();
        NotificationManagerCompat.from(context).notify(tag, id, notification);
    }

    private static void ensureChannel(@NonNull Context context) {
        context.getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(
                CHANNEL_REMINDERS, context.getString(R.string.reminder_channel_name), NotificationManager.IMPORTANCE_DEFAULT));
    }
}

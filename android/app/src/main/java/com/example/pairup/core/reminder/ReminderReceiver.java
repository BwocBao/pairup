package com.example.pairup.core.reminder;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.example.pairup.R;
import com.example.pairup.core.SettingsPrefs;
import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Nhận báo thức của {@link ReminderScheduler} và ĐỔ CHUÔNG như báo thức (không chỉ hiện thông báo);
 * cũng đặt lại mọi báo thức sau khi máy khởi động lại hoặc app được cập nhật (khi đó hệ điều hành xóa hết báo thức).
 *
 * <p>Kênh thông báo {@link #CHANNEL_ALARM} dùng âm thanh báo thức, độ ưu tiên cao và full-screen intent mở
 * {@link ReminderAlarmActivity} (màn hình đổ chuông lặp). Kênh cũ {@code reminders} không đổi được âm thanh/độ ưu tiên
 * sau khi đã tạo nên phải dùng ID mới. Nếu hệ thống chặn full-screen intent, thông báo vẫn kêu nhờ âm thanh của kênh và
 * cờ {@link Notification#FLAG_INSISTENT}.</p>
 */
public final class ReminderReceiver extends BroadcastReceiver {

    static final String CHANNEL_ALARM = "reminders_alarm";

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
        post(context, TAG_DAILY, 1,
                context.getString(R.string.reminder_daily_title),
                context.getString(R.string.reminder_daily_text));
    }

    private static void showAppointment(@NonNull Context context, long appointmentMillis, @NonNull String peerName) {
        String who = peerName.isEmpty() ? context.getString(R.string.reminder_unknown_peer) : peerName;
        int left = ReminderPlan.minutesLeft(appointmentMillis, System.currentTimeMillis());
        String time = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(new Date(appointmentMillis));
        String title = left > 0 ? context.getString(R.string.reminder_appointment_title, who) : context.getString(R.string.reminder_appointment_title_now, who);
        String text = left > 0 ? context.getString(R.string.reminder_appointment_text, left, time) : context.getString(R.string.reminder_appointment_text_now);
        post(context, TAG_APPOINTMENT, appointmentNotificationId(appointmentMillis), title, text);
    }

    /** Mã thông báo của một lịch hẹn: mỗi mốc giờ một mã để các lịch không đè nhau. */
    static int appointmentNotificationId(long appointmentMillis) {
        return (int) (appointmentMillis / 60_000L);
    }

    /** Hủy thông báo (và tiếng chuông) của một lịch hẹn, ví dụ khi người dùng bấm "Hủy" trên thẻ lịch hẹn. */
    static void cancelAppointmentNotification(@NonNull Context context, long appointmentMillis) {
        NotificationManagerCompat.from(context)
                .cancel(TAG_APPOINTMENT, appointmentNotificationId(appointmentMillis));
    }

    /**
     * Hiện một báo thức nhắc. Cặp (tag, id) làm khóa: nhắc hằng ngày dùng id cố định (ghi đè nhau), mỗi lịch hẹn một id
     * theo giờ hẹn (không đè nhau). Báo thức đổ chuông tới khi người dùng bấm "Tắt".
     */
    @SuppressLint("MissingPermission")      // đã kiểm tra quyền POST_NOTIFICATIONS qua ReminderScheduler.canNotify
    private static void post(@NonNull Context context, @NonNull String tag, int id,
                             @NonNull String title, @NonNull String text) {
        if (!ReminderScheduler.canNotify(context)) {
            return;             // người dùng đã từ chối quyền thông báo (Android 13+): không hiện được
        }
        ensureAlarmChannel(context);

        Intent alarm = ReminderAlarmActivity.intent(context, tag, id, title, text);
        PendingIntent fullScreen = PendingIntent.getActivity(context, id, alarm,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        // Nút "Tắt" mở lại màn đổ chuông với cờ hủy: nếu màn đang kêu thì onNewIntent dừng ngay,
        // nếu chưa mở được (full-screen intent bị chặn) thì hủy thông báo rồi đóng luôn.
        PendingIntent dismiss = PendingIntent.getActivity(context, id,
                ReminderAlarmActivity.dismissIntent(context, tag, id),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification notification = new NotificationCompat.Builder(context, CHANNEL_ALARM)
                .setSmallIcon(R.drawable.ic_stat_pairup)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .setContentIntent(fullScreen)
                .setFullScreenIntent(fullScreen, true)
                .addAction(0, context.getString(R.string.reminder_alarm_dismiss), dismiss)
                .build();
        notification.flags |= Notification.FLAG_INSISTENT;     // âm thanh lặp lại nếu màn hình đổ chuông không mở được
        NotificationManagerCompat.from(context).notify(tag, id, notification);
    }

    /** Kênh báo thức: âm thanh chuông báo thức, ưu tiên cao, rung, hiện trên màn hình khóa. */
    private static void ensureAlarmChannel(@NonNull Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager.getNotificationChannel(CHANNEL_ALARM) != null) {
            return;
        }
        Uri sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (sound == null) {
            sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
        }
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ALARM, context.getString(R.string.reminder_alarm_channel_name), NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription(context.getString(R.string.reminder_alarm_subtitle));
        channel.setLockscreenVisibility(NotificationCompat.VISIBILITY_PUBLIC);
        channel.enableVibration(true);
        channel.setVibrationPattern(new long[]{0, 700, 500, 700, 500});
        if (sound != null) {
            channel.setSound(sound, new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build());
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            channel.setAllowBubbles(false);
        }
        manager.createNotificationChannel(channel);
    }
}

package com.example.pairup.core.reminder;

import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;
import android.view.WindowManager;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationManagerCompat;

import com.example.pairup.R;

/**
 * Màn hình đổ chuông khi báo thức nhắc luyện / hẹn lịch nổ (mở từ full-screen intent của
 * {@link ReminderReceiver}). Tự phát chuông LẶP LẠI và rung cho tới khi người dùng bấm "Tắt".
 *
 * <p>Mở được trên màn hình khóa ({@code setShowWhenLocked}/{@code setTurnScreenOn}) và giữ màn hình sáng.
 * Khi mở, thông báo đang kêu bị hủy để không trùng âm thanh; activity tự phát chuông bằng {@link MediaPlayer}.</p>
 */
public class ReminderAlarmActivity extends AppCompatActivity {

    private static final String TAG = "ReminderAlarm";
    private static final String EXTRA_TAG = "notification_tag";
    private static final String EXTRA_ID = "notification_id";
    private static final String EXTRA_TITLE = "alarm_title";
    private static final String EXTRA_TEXT = "alarm_text";
    /** Nút "Tắt" trên thông báo: chỉ hủy thông báo và dừng chuông, không mở màn hình. */
    private static final String EXTRA_DISMISS = "alarm_dismiss";

    /*
     * Hai PendingIntent (mở màn đổ chuông và nút "Tắt") dùng chung requestCode + component, mà PendingIntent
     * so sánh KHÔNG tính extras. Nếu trùng action thì FLAG_UPDATE_CURRENT sẽ ghi đè extras của nhau, khiến
     * full-screen intent mở màn hình với cờ hủy và tắt ngay. Vì vậy mỗi intent phải có action riêng.
     */
    private static final String ACTION_RING = "com.example.pairup.action.REMINDER_ALARM_RING";
    private static final String ACTION_DISMISS = "com.example.pairup.action.REMINDER_ALARM_DISMISS";

    @Nullable
    private MediaPlayer player;
    @Nullable
    private Vibrator vibrator;
    @Nullable
    private String notificationTag;
    private int notificationId;

    /** Intent mở màn hình đổ chuông, mang theo nội dung nhắc và khóa thông báo cần hủy. */
    @NonNull
    static Intent intent(@NonNull Context context, @NonNull String tag, int id,
                         @NonNull String title, @NonNull String text) {
        return new Intent(context, ReminderAlarmActivity.class)
                .setAction(ACTION_RING)
                .putExtra(EXTRA_TAG, tag)
                .putExtra(EXTRA_ID, id)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_TEXT, text)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP
                        | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
    }

    /** Intent của nút "Tắt" trên thông báo: dừng chuông (nếu màn đang mở) và gỡ thông báo. */
    @NonNull
    static Intent dismissIntent(@NonNull Context context, @NonNull String tag, int id) {
        return new Intent(context, ReminderAlarmActivity.class)
                .setAction(ACTION_DISMISS)
                .putExtra(EXTRA_TAG, tag)
                .putExtra(EXTRA_ID, id)
                .putExtra(EXTRA_DISMISS, true)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP
                        | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (readDismiss(getIntent())) {
            return;             // nút "Tắt" khi màn đổ chuông chưa mở: chỉ gỡ thông báo
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        setContentView(R.layout.activity_reminder_alarm);
        bind(getIntent());

        findViewById(R.id.btn_alarm_dismiss).setOnClickListener(v -> dismiss());
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                dismiss();
            }
        });
    }

    @Override
    protected void onNewIntent(@NonNull Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (readDismiss(intent)) {
            return;
        }
        bind(intent);
    }

    /** Đọc khóa thông báo; nếu là lệnh hủy thì gỡ thông báo, dừng chuông và đóng màn hình. */
    private boolean readDismiss(@Nullable Intent intent) {
        if (intent == null) {
            return false;
        }
        notificationTag = intent.getStringExtra(EXTRA_TAG);
        notificationId = intent.getIntExtra(EXTRA_ID, 0);
        if (!intent.getBooleanExtra(EXTRA_DISMISS, false)) {
            return false;
        }
        dismiss();
        return true;
    }

    private void bind(@Nullable Intent intent) {
        String title = intent == null ? null : intent.getStringExtra(EXTRA_TITLE);
        String text = intent == null ? null : intent.getStringExtra(EXTRA_TEXT);
        notificationTag = intent == null ? null : intent.getStringExtra(EXTRA_TAG);
        notificationId = intent == null ? 0 : intent.getIntExtra(EXTRA_ID, 0);

        TextView titleView = findViewById(R.id.tv_alarm_title);
        TextView textView = findViewById(R.id.tv_alarm_text);
        titleView.setText(title == null ? getString(R.string.reminder_daily_title) : title);
        textView.setText(text == null ? getString(R.string.reminder_daily_text) : text);

        // Thông báo đang kêu: hủy trước để tiếng chuông của kênh không chồng lên tiếng chuông của màn này.
        cancelNotification();
        startRinging();
        startVibrating();
    }

    private void cancelNotification() {
        if (notificationTag != null) {
            NotificationManagerCompat.from(this).cancel(notificationTag, notificationId);
        }
    }

    private void startRinging() {
        stopRinging();
        Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (uri == null) {
            uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
        }
        if (uri == null) {
            return;
        }
        try {
            MediaPlayer created = new MediaPlayer();
            created.setDataSource(this, uri);
            created.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build());
            created.setLooping(true);
            created.prepare();
            created.start();
            player = created;
        } catch (Exception e) {
            Log.w(TAG, "không phát được chuông báo thức", e);
        }
    }

    private void stopRinging() {
        if (player != null) {
            try {
                player.stop();
            } catch (IllegalStateException ignored) {
                // đã dừng/giải phóng: bỏ qua
            }
            player.release();
            player = null;
        }
    }

    private void startVibrating() {
        stopVibrating();
        Vibrator created = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        if (created == null || !created.hasVibrator()) {
            return;
        }
        created.vibrate(VibrationEffect.createWaveform(new long[]{0, 700, 500, 700, 500}, 0));
        vibrator = created;
    }

    private void stopVibrating() {
        if (vibrator != null) {
            vibrator.cancel();
            vibrator = null;
        }
    }

    /** Nút "Tắt": dừng chuông + rung, gỡ thông báo và đóng màn hình. */
    private void dismiss() {
        stopRinging();
        stopVibrating();
        cancelNotification();
        finish();
    }

    @Override
    protected void onDestroy() {
        stopRinging();
        stopVibrating();
        super.onDestroy();
    }
}

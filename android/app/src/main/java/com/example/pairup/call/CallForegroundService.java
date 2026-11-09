package com.example.pairup.call;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.example.pairup.R;
import com.example.pairup.main.MainActivity;

/**
 * Dịch vụ nền giữ cuộc gọi sống khi người dùng sang app khác hoặc tắt màn hình: từ Android 10 trở đi hệ thống ngắt micro và camera của app ở nền,
 * trừ khi app có dịch vụ nền loại micro/camera kèm một thông báo đang hiện. Thông báo này cũng là lối quay lại màn gọi.
 *
 * <p>{@link CallController} bật khi cuộc gọi vào phòng và tắt khi kết thúc. Android 12 trở lên cấm bật dịch vụ nền từ lúc app ở nền: lúc đó chỉ ghi log
 * (cuộc gọi vẫn chạy, chỉ là có thể bị ngắt tiếng khi ra nền).</p>
 */
public final class CallForegroundService extends Service {

    private static final String TAG = "CallService";
    private static final String CHANNEL = "call_ongoing";
    private static final int NOTIFICATION_ID = 4001;
    private static final String EXTRA_NAME = "peerName";

    public static void start(@NonNull Context context, @NonNull String peerName) {
        try {
            ContextCompat.startForegroundService(context, new Intent(context, CallForegroundService.class).putExtra(EXTRA_NAME, peerName));
        } catch (RuntimeException e) {
            Log.w(TAG, "không bật được dịch vụ nền (app đang ở nền?)", e);
        }
    }

    public static void stop(@NonNull Context context) {
        context.stopService(new Intent(context, CallForegroundService.class));
    }

    /**
     * Bật chế độ "dịch vụ nền" kèm thông báo cố định để hệ điều hành KHÔNG cắt micro và camera khi người dùng ra màn hình chính. Từ Android 10 bật kèm
     * loại dịch vụ micro và camera (khai báo cả trong AndroidManifest) để hệ điều hành cho phép tiếp tục dùng chúng khi app ở nền. Kênh thông báo mức THẤP (không âm thanh); chạm vào thông báo quay lại màn gọi.
     * START_NOT_STICKY: nếu hệ điều hành giết dịch vụ thì KHÔNG tự bật lại, vì cuộc gọi đã mất và không có gì để khôi phục.
     */
    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        String name = intent == null ? null : intent.getStringExtra(EXTRA_NAME);
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, getString(R.string.call_ongoing_channel), NotificationManager.IMPORTANCE_LOW));

        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class)
                        .putExtra(MainActivity.EXTRA_OPEN_CALL_SCREEN, true)
                        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_pairup)
                .setContentTitle(getString(R.string.call_ongoing_title))
                .setContentText(name == null || name.isEmpty() ? getString(R.string.call_ongoing_text_unknown) : getString(R.string.call_ongoing_text, name))
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setOngoing(true)
                .setContentIntent(open)
                .build();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE | ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA);
            } else {
                startForeground(NOTIFICATION_ID, notification);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "không vào được chế độ dịch vụ nền", e);
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}

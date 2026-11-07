package com.example.pairup.core;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

/**
 * Có được phép hiện thông báo không. Dùng chung cho thông báo đẩy ({@code PushNotifier}) và nhắc trên máy ({@code ReminderScheduler}).
 *
 * <p>Quyền POST_NOTIFICATIONS chỉ có từ Android 13. Trên Android 8 đến 12 quyền này KHÔNG tồn tại nên {@code checkSelfPermission} luôn trả "chưa cấp":
 * kiểm quyền không phân biệt phiên bản sẽ khiến mọi thông báo bị bỏ trên máy cũ dù người dùng không hề tắt thông báo. Bản cũ hơn Android 13 thì mặc định được hiện.</p>
 */
public final class NotificationPermission {

    private NotificationPermission() {
    }

    public static boolean isGranted(@NonNull Context context) {
        return isGranted(Build.VERSION.SDK_INT, ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS));
    }

    /** Phần quyết định, tách riêng để kiểm thử trên JVM: {@code permissionState} là kết quả của checkSelfPermission. */
    static boolean isGranted(int sdkInt, int permissionState) {
        return sdkInt < Build.VERSION_CODES.TIRAMISU || permissionState == PackageManager.PERMISSION_GRANTED;
    }
}

package com.example.pairup.core;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.pm.PackageManager;
import org.junit.Test;

/** Quyền thông báo: chỉ Android 13 trở lên mới bị chặn khi chưa cấp; Android 8 đến 12 (quyền không tồn tại) luôn được hiện. */
public class NotificationPermissionTest {

    private static final int DENIED = PackageManager.PERMISSION_DENIED;
    private static final int GRANTED = PackageManager.PERMISSION_GRANTED;

    @Test
    public void olderThanAndroid13AlwaysAllowsEvenThoughTheSystemReportsDenied() {
        assertTrue("Android 8", NotificationPermission.isGranted(26, DENIED));
        assertTrue("Android 12", NotificationPermission.isGranted(32, DENIED));
    }

    @Test
    public void android13AndNewerFollowsTheUsersChoice() {
        assertFalse("Android 13 từ chối", NotificationPermission.isGranted(33, DENIED));
        assertTrue("Android 13 cho phép", NotificationPermission.isGranted(33, GRANTED));
        assertFalse("Android 15 từ chối", NotificationPermission.isGranted(35, DENIED));
        assertTrue("Android 15 cho phép", NotificationPermission.isGranted(35, GRANTED));
    }
}

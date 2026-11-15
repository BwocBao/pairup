package com.example.pairup;

import android.app.Application;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import com.example.pairup.auth.login.LoginActivity;
import com.example.pairup.call.CallController;
import com.example.pairup.match.MatchController;
import com.example.pairup.core.reminder.ReminderScheduler;
import com.example.pairup.data.ChatRealtime;
import com.example.pairup.data.EncryptedTokenStore;
import com.example.pairup.push.PushTokens;
import com.example.pairup.network.ApiClient;

/** Application: dựng sẵn tầng mạng (token store + Retrofit) trước khi màn đầu tiên mở. */
public class PairUpApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        ApiClient.init(new EncryptedTokenStore(this), this::openLoginScreen);
        ChatRealtime.init(this);
        CallController.init(this);
        MatchController.init(this);
        PushTokens.init(this);
        ReminderScheduler.init(this);
        ReminderScheduler.rescheduleAll(this);      // báo thức mất khi máy khởi động lại hoặc app được cập nhật: đặt lại từ cài đặt đã lưu
    }

    /**
     * Phiên đăng nhập hết hạn (PairUpAuth đã xóa token): đưa người dùng về màn Đăng nhập, xóa các màn đang mở.
     * Có thể được gọi từ luồng OkHttp nên phải chuyển sang main thread.
     */
    private void openLoginScreen() {
        new Handler(Looper.getMainLooper()).post(() -> {
            ChatRealtime.stopIfInitialized();
            PushTokens.onLoggedOut();
            CallController.onLoggedOut();
            MatchController.onLoggedOut();
            ReminderScheduler.onLoggedOut();
            Intent intent = new Intent(this, LoginActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
        });
    }
}

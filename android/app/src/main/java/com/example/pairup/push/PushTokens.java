package com.example.pairup.push;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.network.ApiClient;
import com.example.pairup.network.ApiModels.FcmTokenRequest;
import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.FirebaseMessaging;
import java.util.concurrent.atomic.AtomicBoolean;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Giữ mã thiết bị FCM của máy này khớp với tài khoản đang đăng nhập trên server.
 *
 * <ul>
 *   <li>{@link #register()}: sau khi đăng nhập, mỗi lần mở app, và khi Firebase đổi mã ({@link #send}). Server gắn mã vào tài khoản,
 *       đổi tài khoản trên cùng máy thì mã chuyển sang người mới.</li>
 *   <li>{@link #unregister}: TRƯỚC khi đăng xuất, để tài khoản cũ không còn nhận cuộc gọi hay tin nhắn trên máy này.</li>
 * </ul>
 *
 * <p>Không có {@code google-services.json} thì Firebase không khởi tạo ({@link #available()} = false): mọi hàm ở đây im lặng bỏ qua, app vẫn chạy
 * (chỉ không nhận được thông báo đẩy). Lỗi mạng khi đăng ký chỉ ghi log: lần mở app sau sẽ đăng ký lại.</p>
 */
public final class PushTokens {

    private static final String TAG = "PushTokens";
    /** Chờ Firebase trả mã tối đa bấy nhiêu ms khi đăng xuất, quá thì đăng xuất luôn (không để người dùng kẹt ở nút Đăng xuất khi mất mạng). */
    private static final long UNREGISTER_WAIT_MS = 3000;

    @Nullable
    private static Application app;

    private PushTokens() {
    }

    public static void init(@NonNull Application application) {
        app = application;
    }

    /** Firebase có sẵn dùng không (chỉ khi build có {@code google-services.json}). */
    static boolean available() {
        return app != null && !FirebaseApp.getApps(app).isEmpty();
    }

    /** Lấy mã hiện tại rồi báo server. Chưa đăng nhập hoặc không có Firebase thì bỏ qua. */
    public static void register() {
        if (!available() || !ApiClient.get().hasSession()) {
            return;
        }
        FirebaseMessaging.getInstance().getToken()
                .addOnSuccessListener(PushTokens::send)
                .addOnFailureListener(e -> Log.w(TAG, "không lấy được mã FCM", e));
    }

    /** Báo server mã này thuộc tài khoản đang đăng nhập (cũng được gọi từ {@code onNewToken}). */
    static void send(@NonNull String token) {
        if (!ApiClient.get().hasSession()) {
            return;
        }
        ApiClient.get().api().registerFcmToken(new FcmTokenRequest(token)).enqueue(new Callback<Void>() {
            @Override
            public void onResponse(@NonNull Call<Void> call, @NonNull Response<Void> response) {
                if (!response.isSuccessful()) {
                    Log.w(TAG, "đăng ký mã FCM bị từ chối: " + response.code());
                }
            }

            @Override
            public void onFailure(@NonNull Call<Void> call, @NonNull Throwable t) {
                Log.w(TAG, "đăng ký mã FCM lỗi mạng", t);
            }
        });
    }

    /**
     * Gỡ mã của máy này khỏi tài khoản rồi chạy {@code then} (đúng MỘT lần, dù gỡ thành công, lỗi hay quá hạn chờ).
     * Gọi lúc token đăng nhập còn hiệu lực, nên phải đặt TRƯỚC bước xóa token.
     */
    public static void unregister(@NonNull Runnable then) {
        if (!available() || !ApiClient.get().hasSession()) {
            then.run();
            return;
        }
        AtomicBoolean done = new AtomicBoolean();
        Runnable once = () -> {
            if (done.compareAndSet(false, true)) {
                then.run();
            }
        };
        Handler main = new Handler(Looper.getMainLooper());
        main.postDelayed(once, UNREGISTER_WAIT_MS);
        FirebaseMessaging.getInstance().getToken()
                .addOnSuccessListener(token -> ApiClient.get().api().unregisterFcmToken(new FcmTokenRequest(token)).enqueue(new Callback<Void>() {
                    @Override
                    public void onResponse(@NonNull Call<Void> call, @NonNull Response<Void> response) {
                        main.post(once);
                    }

                    @Override
                    public void onFailure(@NonNull Call<Void> call, @NonNull Throwable t) {
                        main.post(once);
                    }
                }))
                .addOnFailureListener(e -> main.post(once));
    }

    /** Đã đăng xuất: xóa các thông báo còn trên thanh trạng thái (của tài khoản cũ). */
    public static void onLoggedOut() {
        if (app != null) {
            PushNotifier.cancelAll(app);
        }
    }
}

package com.example.pairup.network;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import com.example.pairup.BuildConfig;
import com.example.pairup.LoginActivity;
import com.example.pairup.data.EncryptedTokenStore;

/**
 * Điểm truy cập duy nhất tới backend.
 *
 * <p>Khởi tạo một lần trong {@link com.example.pairup.PairUpApp} rồi dùng
 * {@link #get()} ở Repository. Giữ luôn {@link PairUpAuth.Client} đã lắp sẵn
 * interceptor/authenticator để mọi API cần đăng nhập tự có token.</p>
 */
public final class ApiClient {

    private static volatile ApiClient instance;

    private final EncryptedTokenStore tokenStore;
    private final PairUpAuth.Client client;

    private ApiClient(Context appContext) {
        tokenStore = new EncryptedTokenStore(appContext);
        client = PairUpAuth.create(
                BuildConfig.API_BASE_URL,
                tokenStore,
                () -> openLoginScreen(appContext)
        );
    }

    /** Gọi một lần khi app khởi động (Application.onCreate). */
    public static void init(Context context) {
        if (instance == null) {
            synchronized (ApiClient.class) {
                if (instance == null) {
                    instance = new ApiClient(context.getApplicationContext());
                }
            }
        }
    }

    public static ApiClient get() {
        ApiClient current = instance;
        if (current == null) {
            throw new IllegalStateException("ApiClient chưa được init trong PairUpApp");
        }
        return current;
    }

    public PairUpApi api() {
        return client.api;
    }

    public PairUpAuth.SessionManager session() {
        return client.session;
    }

    /** Đã có token trên máy hay chưa (dùng cho Splash để vào thẳng màn chính). */
    public boolean hasSession() {
        return tokenStore.accessToken() != null;
    }

    /**
     * Refresh token hết hạn/bị thu hồi: PairUpAuth đã xoá token, chỉ cần đưa người dùng
     * về màn Đăng nhập. Có thể được gọi từ luồng OkHttp nên phải chuyển sang main thread.
     */
    private static void openLoginScreen(Context appContext) {
        new Handler(Looper.getMainLooper()).post(() -> {
            Intent intent = new Intent(appContext, LoginActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            appContext.startActivity(intent);
        });
    }
}

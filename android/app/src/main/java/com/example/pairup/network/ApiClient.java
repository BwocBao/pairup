package com.example.pairup.network;

import com.example.pairup.BuildConfig;

/**
 * Điểm truy cập duy nhất tới backend.
 *
 * <p>Khởi tạo một lần trong {@link com.example.pairup.PairUpApp} rồi dùng
 * {@link #get()} ở Repository. Giữ luôn {@link PairUpAuth.Client} đã lắp sẵn
 * interceptor/authenticator để mọi API cần đăng nhập tự có token.</p>
 */
public final class ApiClient {

    private static volatile ApiClient instance;

    private final PairUpAuth.TokenStore tokenStore;
    private final PairUpAuth.Client client;

    private ApiClient(PairUpAuth.TokenStore tokenStore, Runnable onSessionExpired) {
        this.tokenStore = tokenStore;
        client = PairUpAuth.create(
                BuildConfig.API_BASE_URL,
                tokenStore,
                onSessionExpired
        );
    }

    /**
     * Gọi một lần khi app khởi động (Application.onCreate).
     *
     * @param tokenStore       nơi lưu token, do tầng ngoài tạo và truyền vào (thường là
     *                         {@code data.EncryptedTokenStore}) để {@code network/} không phụ thuộc {@code data/}.
     * @param onSessionExpired chạy khi refresh token hết hạn/bị thu hồi (token đã bị xóa). Có thể được gọi từ luồng
     *                         OkHttp nên phía gọi phải tự chuyển sang main thread. Truyền từ ngoài vào để tầng
     *                         network không phụ thuộc vào màn hình nào.
     */
    public static void init(PairUpAuth.TokenStore tokenStore, Runnable onSessionExpired) {
        if (instance == null) {
            synchronized (ApiClient.class) {
                if (instance == null) {
                    instance = new ApiClient(tokenStore, onSessionExpired);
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

    /** OkHttpClient dùng chung (cho kết nối WebSocket). */
    public okhttp3.OkHttpClient http() {
        return client.http;
    }

    /** Đã có token trên máy hay chưa (dùng cho Splash để vào thẳng màn chính). */
    public boolean hasSession() {
        return tokenStore.accessToken() != null;
    }
}

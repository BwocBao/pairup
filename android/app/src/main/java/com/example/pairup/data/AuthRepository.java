package com.example.pairup.data;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;


import com.example.pairup.network.ApiClient;
import com.example.pairup.network.ApiModels.ApiError;
import com.example.pairup.network.ApiModels.AuthResponse;
import com.example.pairup.network.ApiModels.EmailRequest;
import com.example.pairup.network.ApiModels.RegisterRequest;
import com.example.pairup.network.ApiModels.RegisterResponse;
import com.example.pairup.network.ApiModels.VerifyEmailRequest;
import com.example.pairup.network.PairUpApi;
import com.example.pairup.network.PairUpAuth;
import java.io.IOException;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Response;

/**
 * Tầng dữ liệu cho tài khoản: đăng ký, xác nhận email, gửi lại mã.
 *
 * <p>Retrofit gọi bất đồng bộ; mọi callback được đẩy về main thread để ViewModel/fragment
 * cập nhật UI an toàn. Lỗi server được đổi thành câu tiếng Việt hiển thị được ngay.</p>
 */
public final class AuthRepository {

    public interface Callback<T> {
        void onSuccess(T data);

        void onError(String message);
    }

    private static final String MSG_NETWORK =
            "Không kết nối được tới máy chủ. Kiểm tra mạng rồi thử lại.";
    private static final String MSG_UNKNOWN =
            "Đã xảy ra lỗi. Vui lòng thử lại.";

    private final PairUpApi api;
    private final PairUpAuth.SessionManager session;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public AuthRepository() {
        ApiClient client = ApiClient.get();
        this.api = client.api();
        this.session = client.session();
    }

    /** Tạo tài khoản (chưa có token, server gửi mã 6 số tới email). */
    public void register(RegisterRequest request, Callback<RegisterResponse> callback) {
        api.register(request).enqueue(new ResultCallback<>(callback, false));
    }

    /** Xác nhận email: thành công là đã đăng nhập, token được lưu lại ngay. */
    public void verifyEmail(String email, String code, String deviceName,
                            Callback<AuthResponse> callback) {
        api.verifyEmail(new VerifyEmailRequest(email, code, deviceName))
                .enqueue(new ResultCallback<AuthResponse>(callback, false) {
                    @Override
                    void deliver(AuthResponse data) {
                        session.onLoggedIn(data);
                        super.deliver(data);
                    }
                });
    }

    /** Gửi lại mã xác nhận (server trả 204, không có nội dung). */
    public void resendVerification(String email, Callback<Void> callback) {
        api.resendVerification(new EmailRequest(email))
                .enqueue(new ResultCallback<>(callback, true));
    }

    private class ResultCallback<T> implements retrofit2.Callback<T> {

        private final Callback<T> callback;
        private final boolean allowEmptyBody;

        ResultCallback(Callback<T> callback, boolean allowEmptyBody) {
            this.callback = callback;
            this.allowEmptyBody = allowEmptyBody;
        }

        @Override
        public void onResponse(@NonNull Call<T> call, @NonNull Response<T> response) {
            if (response.isSuccessful()) {
                T body = response.body();
                if (body == null && !allowEmptyBody) {
                    postError(callback, MSG_UNKNOWN);
                } else {
                    deliver(body);
                }
                return;
            }
            ApiError error = PairUpAuth.parseError(response);
            postError(callback, messageFor(error, response.code()));
        }

        @Override
        public void onFailure(@NonNull Call<T> call, @NonNull Throwable t) {
            postError(callback, t instanceof IOException ? MSG_NETWORK : MSG_UNKNOWN);
        }

        /** Cho lớp con (verifyEmail) lưu token trước khi báo thành công. */
        void deliver(T data) {
            postSuccess(callback, data);
        }
    }

    private <T> void postSuccess(Callback<T> callback, T data) {
        mainHandler.post(() -> callback.onSuccess(data));
    }

    private <T> void postError(Callback<T> callback, String message) {
        mainHandler.post(() -> callback.onError(message));
    }

    /** Đổi mã lỗi ổn định của server thành câu hiển thị cho người dùng. */
    private static String messageFor(ApiError error, int httpCode) {
        String code = error.code != null ? error.code : "";
        switch (code) {
            case "EMAIL_TAKEN":
                return "Email này đã được đăng ký. Hãy đăng nhập hoặc dùng email khác.";
            case "INVALID_CODE":
                return "Mã xác nhận không đúng hoặc đã hết hạn.";
            case "TOO_MANY_REQUESTS":
                return "Bạn thao tác quá nhanh. Vui lòng thử lại sau ít phút.";
            case "VALIDATION_ERROR":
                return firstDetailOr(error, "Thông tin chưa hợp lệ. Vui lòng kiểm tra lại.");
            default:
                if (error.message != null && !error.message.trim().isEmpty()) {
                    return error.message;
                }
                return "Đã xảy ra lỗi (HTTP " + httpCode + "). Vui lòng thử lại.";
        }
    }

    private static String firstDetailOr(ApiError error, String fallback) {
        Map<String, String> details = error.details;
        if (details != null) {
            for (String detail : details.values()) {
                if (detail != null && !detail.trim().isEmpty()) {
                    return detail;
                }
            }
        }
        return fallback;
    }
}

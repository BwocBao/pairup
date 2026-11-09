package com.example.pairup.data;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.example.pairup.network.ApiModels.ApiError;
import com.example.pairup.network.PairUpAuth;
import java.io.IOException;

import retrofit2.Call;
import retrofit2.Response;

/**
 * Nhận kết quả của một lời gọi Retrofit bất đồng bộ và chuyển thành {@link AuthRepository.Callback} trên MAIN THREAD, để ViewModel và màn hình
 * cập nhật giao diện an toàn. Dùng chung cho mọi Repository ({@link AuthRepository}, {@link ProfileRepository}...).
 *
 * <ul>
 *   <li>Thành công: gọi {@link #deliver}. Lớp con ghi đè {@code deliver} khi cần làm gì đó TRƯỚC khi báo thành công (ví dụ lưu token).</li>
 *   <li>Server trả lỗi (4xx/5xx): đọc mã lỗi chuẩn rồi đổi thành câu tiếng Việt bằng {@link AuthErrors}.</li>
 *   <li>Lỗi mạng: câu "Không kết nối được tới máy chủ".</li>
 * </ul>
 *
 * @param <T> kiểu dữ liệu trả về; {@code allowEmptyBody} = true cho các API trả 204 (không có nội dung)
 */
class ResultCallback<T> implements retrofit2.Callback<T> {

    static final String MSG_NETWORK = "Không kết nối được tới máy chủ. Kiểm tra mạng rồi thử lại.";
    static final String MSG_UNKNOWN = "Đã xảy ra lỗi. Vui lòng thử lại.";

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final AuthRepository.Callback<T> callback;
    private final boolean allowEmptyBody;

    ResultCallback(AuthRepository.Callback<T> callback, boolean allowEmptyBody) {
        this.callback = callback;
        this.allowEmptyBody = allowEmptyBody;
    }

    /**
     * Server đã trả lời (retrofit không ném lỗi với 4xx/5xx nên phải tự kiểm tra). Ba nhánh: 2xx có nội dung (hoặc 204 khi {@code allowEmptyBody}) là thành công;
     * 2xx thiếu nội dung mà không cho phép rỗng là lỗi lạ; còn lại đọc mã lỗi chuẩn của server rồi đổi sang câu tiếng Việt.
     */
    @Override
    public void onResponse(@NonNull Call<T> call, @NonNull Response<T> response) {
        if (response.isSuccessful()) {
            T body = response.body();
            if (body == null && !allowEmptyBody) {
                postError(callback, "", MSG_UNKNOWN);
            } else {
                deliver(body);
            }
            return;
        }
        ApiError error = PairUpAuth.parseError(response);
        postError(callback, error.code != null ? error.code : "", AuthErrors.messageFor(error, response.code()));
    }

    @Override
    public void onFailure(@NonNull Call<T> call, @NonNull Throwable t) {
        postError(callback, "", t instanceof IOException ? MSG_NETWORK : MSG_UNKNOWN);
    }

    /** Báo thành công (đã ở luồng gọi mạng, sẽ được chuyển sang main thread). Lớp con có thể làm việc phụ trước rồi gọi {@code super}. */
    void deliver(T data) {
        postSuccess(callback, data);
    }

    static <T> void postSuccess(AuthRepository.Callback<T> callback, T data) {
        MAIN.post(() -> callback.onSuccess(data));
    }

    static <T> void postError(AuthRepository.Callback<T> callback, String code, String message) {
        MAIN.post(() -> callback.onError(code, message));
    }
}

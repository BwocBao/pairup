package com.example.pairup.data;

import com.example.pairup.network.ApiClient;
import com.example.pairup.network.ApiModels.FeedbackRequest;
import com.example.pairup.network.ApiModels.FeedbackResponse;
import com.example.pairup.network.ApiModels.ScreenshotResponse;
import com.example.pairup.network.PairUpApi;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;

/**
 * Tầng dữ liệu cho GÓP Ý và BÁO LỖI: gửi nội dung, rồi (nếu có) đính kèm ảnh chụp màn hình bằng một lời gọi thứ hai, vì server nhận nội dung bằng JSON
 * còn ảnh bằng multipart. Cùng quy ước với {@link AuthRepository}: gọi bất đồng bộ, kết quả về main thread, lỗi server đã đổi thành câu tiếng Việt.
 */
public final class FeedbackRepository {

    private static final MediaType JPEG = MediaType.get("image/jpeg");

    private final PairUpApi api;

    public FeedbackRepository() {
        this.api = ApiClient.get().api();
    }

    /** Gửi góp ý hoặc báo lỗi. Trả mã góp ý. Tối đa 5 lần mỗi giờ (quá thì lỗi "thao tác quá nhanh"). */
    public void send(FeedbackRequest request, AuthRepository.Callback<FeedbackResponse> callback) {
        api.sendFeedback(request).enqueue(new ResultCallback<>(callback, false));
    }

    /**
     * Đính kèm ảnh chụp màn hình vào góp ý đã gửi ({@code jpeg} là ảnh đã nén bởi {@link com.example.pairup.core.ImageCompressor}, tối đa 2 MB).
     * Tên phần multipart PHẢI là "file". Lỗi ở đây KHÔNG làm mất góp ý đã gửi.
     */
    public void attachScreenshot(long feedbackId, byte[] jpeg, AuthRepository.Callback<ScreenshotResponse> callback) {
        MultipartBody.Part part = MultipartBody.Part.createFormData("file", "screenshot.jpg", RequestBody.create(jpeg, JPEG));
        api.attachFeedbackScreenshot(feedbackId, part).enqueue(new ResultCallback<>(callback, false));
    }
}

package com.example.pairup.data;

import androidx.annotation.Nullable;
import com.example.pairup.network.ApiClient;
import com.example.pairup.network.ApiModels.LevelHistory;
import com.example.pairup.network.ApiModels.MatchHistoryPage;
import com.example.pairup.network.ApiModels.ProgressResponse;
import com.example.pairup.network.PairUpApi;

/**
 * Tầng dữ liệu cho TIẾN BỘ và LỊCH SỬ LUYỆN TẬP: số liệu thời gian nói, tiến độ lên trình độ, hành trình trình độ và danh sách các buổi luyện với người.
 * Cùng quy ước với {@link AuthRepository}: gọi bất đồng bộ, kết quả về main thread, lỗi server đã đổi thành câu tiếng Việt.
 */
public final class ProgressRepository {

    private final PairUpApi api;

    public ProgressRepository() {
        this.api = ApiClient.get().api();
    }

    /** Chuỗi ngày, tổng thời gian nói (tuần, tháng, tất cả), biểu đồ {@code days} ngày gần nhất (1 đến 90) và tiến độ lên trình độ. */
    public void progress(int days, AuthRepository.Callback<ProgressResponse> callback) {
        api.progress(days).enqueue(new ResultCallback<>(callback, false));
    }

    /** Hành trình trình độ (A2 → B1 → B2 kèm ngày), cũ nhất ở đầu. Luôn có ít nhất một bước (trình độ chọn lúc đăng ký). */
    public void levelHistory(AuthRepository.Callback<LevelHistory> callback) {
        api.levelHistory().enqueue(new ResultCallback<>(callback, false));
    }

    /**
     * Một trang các buổi luyện với người đã kết thúc, mới nhất trước. {@code before} là {@code startedAt} của buổi CUỐI trang trước (null cho trang đầu),
     * chỉ dùng khi trang trước có {@code hasMore = true}. {@code limit} 1 đến 50.
     */
    public void matchHistory(@Nullable String before, int limit, AuthRepository.Callback<MatchHistoryPage> callback) {
        api.matchHistory(before, limit).enqueue(new ResultCallback<>(callback, false));
    }
}

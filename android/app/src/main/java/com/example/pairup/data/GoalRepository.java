package com.example.pairup.data;

import com.example.pairup.network.ApiClient;
import com.example.pairup.network.ApiModels.GoalToday;
import com.example.pairup.network.ApiModels.UpdateProfileRequest;
import com.example.pairup.network.ApiModels.User;
import com.example.pairup.network.PairUpApi;

/**
 * Tầng dữ liệu cho MỤC TIÊU HÔM NAY (Trang chủ và màn Mục tiêu): tiến độ trong ngày, chuỗi ngày, các buổi đã luyện, và đổi mục tiêu mỗi ngày.
 *
 * <p>Cùng quy ước với {@link AuthRepository}: gọi bất đồng bộ, kết quả về main thread, lỗi server đã đổi thành câu tiếng Việt.</p>
 */
public final class GoalRepository {

    private final PairUpApi api;

    public GoalRepository() {
        this.api = ApiClient.get().api();
    }

    /**
     * Mục tiêu hôm nay: trạng thái (NOT_STARTED, IN_PROGRESS, ACHIEVED), mục tiêu và số giây đã luyện của hôm nay, chuỗi ngày, và các buổi đã luyện
     * (mới nhất trước). Ngày tính theo giờ Việt Nam, kết thúc lúc 24:00.
     */
    public void today(AuthRepository.Callback<GoalToday> callback) {
        api.goalToday().enqueue(new ResultCallback<>(callback, false));
    }

    /** Hồ sơ của mình (mục tiêu đang đặt {@code dailyGoalMinutes}, tên, ảnh, các mục tiêu học). */
    public void profile(AuthRepository.Callback<User> callback) {
        api.me().enqueue(new ResultCallback<>(callback, false));
    }

    /** Đổi mục tiêu mỗi ngày (chỉ nhận 5, 10, 15, 30 phút). Có hiệu lực TỪ NGÀY MAI; mục tiêu của hôm nay giữ nguyên. Trả hồ sơ mới. */
    public void changeDailyGoal(int minutes, AuthRepository.Callback<User> callback) {
        UpdateProfileRequest request = new UpdateProfileRequest();
        request.dailyGoalMinutes = minutes;
        api.updateProfile(request).enqueue(new ResultCallback<>(callback, false));
    }
}

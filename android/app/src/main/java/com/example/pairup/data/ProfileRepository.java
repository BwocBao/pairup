package com.example.pairup.data;

import com.example.pairup.network.ApiClient;
import com.example.pairup.network.ApiModels.Conversation;
import com.example.pairup.network.ApiModels.GoalToday;
import com.example.pairup.network.ApiModels.Settings;
import com.example.pairup.network.ApiModels.UpdateProfileRequest;
import com.example.pairup.network.ApiModels.UpdateSettingsRequest;
import com.example.pairup.network.ApiModels.User;
import com.example.pairup.network.PairUpApi;

import java.util.ArrayList;
import java.util.List;

import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;

/**
 * Tầng dữ liệu cho HỒ SƠ người dùng: xem và sửa hồ sơ, ảnh đại diện, cài đặt, chuỗi ngày luyện.
 *
 * <p>Cùng quy ước với {@link AuthRepository}: gọi bất đồng bộ, kết quả về main thread, lỗi server đã đổi thành câu tiếng Việt.
 * Tài khoản (đăng nhập, mật khẩu, thiết bị) nằm ở {@link AuthRepository}, không ở đây.</p>
 */
public final class ProfileRepository {

    private static final MediaType JPEG = MediaType.parse("image/jpeg");

    private final PairUpApi api;

    public ProfileRepository() {
        this.api = ApiClient.get().api();
    }

    /** Hồ sơ của người đang đăng nhập (tên, email, trình độ, mục tiêu, ảnh đại diện). */
    public void me(AuthRepository.Callback<User> callback) {
        api.me().enqueue(new ResultCallback<>(callback, false));
    }

    /** Đổi tên hiển thị (1 đến 50 ký tự). Các trường khác không gửi nên giữ nguyên. Trả hồ sơ mới. */
    public void updateDisplayName(String displayName, AuthRepository.Callback<User> callback) {
        UpdateProfileRequest request = new UpdateProfileRequest();
        request.displayName = displayName;
        api.updateProfile(request).enqueue(new ResultCallback<>(callback, false));
    }

    /**
     * Tải ảnh đại diện lên ({@code jpeg} là ảnh đã nén bởi {@link com.example.pairup.core.ImageCompressor}, tối đa 2 MB).
     * Tên phần multipart PHẢI là "file". Trả hồ sơ mới có {@code avatarUrl} mới.
     */
    public void uploadAvatar(byte[] jpeg, AuthRepository.Callback<User> callback) {
        MultipartBody.Part part = MultipartBody.Part.createFormData("file", "avatar.jpg", RequestBody.create(jpeg, JPEG));
        api.uploadAvatar(part).enqueue(new ResultCallback<>(callback, false));
    }

    /** Xóa ảnh đại diện (chưa có ảnh cũng không lỗi). */
    public void deleteAvatar(AuthRepository.Callback<Void> callback) {
        api.deleteAvatar().enqueue(new ResultCallback<>(callback, true));
    }

    /**
     * Những người mình đang chặn: các cuộc trò chuyện có {@code blockStatus = BLOCKED_BY_ME} (server không có API danh sách chặn riêng).
     * Người đã chặn mình ({@code BLOCKED_ME}) không có trong danh sách này.
     */
    public void blockedConversations(AuthRepository.Callback<List<Conversation>> callback) {
        api.conversations().enqueue(new ResultCallback<List<Conversation>>(callback, false) {
            @Override
            void deliver(List<Conversation> all) {
                List<Conversation> blocked = new ArrayList<>();
                for (Conversation c : all) {
                    if ("BLOCKED_BY_ME".equals(c.blockStatus)) {
                        blocked.add(c);
                    }
                }
                super.deliver(blocked);
            }
        });
    }

    /** Bỏ chặn người kia trong cuộc trò chuyện {@code conversationId} (server trả 204 cả khi chưa chặn). */
    public void unblock(long conversationId, AuthRepository.Callback<Void> callback) {
        api.unblock(conversationId).enqueue(new ResultCallback<>(callback, true));
    }

    /** Mục tiêu hôm nay; màn Hồ sơ chỉ dùng chuỗi ngày ({@code streak.current}). */
    public void goalToday(AuthRepository.Callback<GoalToday> callback) {
        api.goalToday().enqueue(new ResultCallback<>(callback, false));
    }

    /** Cài đặt của tài khoản (nhắc luyện tập, giọng gia sư AI, quyền riêng tư, thông báo). */
    public void settings(AuthRepository.Callback<Settings> callback) {
        api.settings().enqueue(new ResultCallback<>(callback, false));
    }

    /** Sửa từng phần: chỉ trường khác null mới được gửi. Trả cài đặt mới. */
    public void updateSettings(UpdateSettingsRequest request, AuthRepository.Callback<Settings> callback) {
        api.updateSettings(request).enqueue(new ResultCallback<>(callback, false));
    }
}

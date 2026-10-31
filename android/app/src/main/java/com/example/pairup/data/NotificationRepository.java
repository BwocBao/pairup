package com.example.pairup.data;

import com.example.pairup.network.ApiClient;
import com.example.pairup.network.ApiModels.Conversation;
import com.example.pairup.network.ApiModels.NotificationPage;
import com.example.pairup.network.PairUpApi;

/**
 * Tầng dữ liệu cho màn THÔNG BÁO: danh sách (phân trang theo mã), đánh dấu đã đọc, và hai việc trả lời lời mời kết bạn ngay trên thẻ thông báo.
 *
 * <p>Cùng quy ước với {@link AuthRepository}: gọi bất đồng bộ, kết quả về main thread, lỗi server đã đổi thành câu tiếng Việt.</p>
 */
public final class NotificationRepository {

    private final PairUpApi api;

    public NotificationRepository() {
        this.api = ApiClient.get().api();
    }

    /**
     * Một trang thông báo, mới nhất trước. {@code before} = mã của dòng CUỐI trang trước (null = từ mới nhất); {@code unreadOnly} cho bộ lọc "Chưa đọc".
     * Kết quả có {@code hasMore} và {@code unreadCount} (tổng số chưa đọc của cả tài khoản).
     */
    public void page(boolean unreadOnly, Long before, int limit, AuthRepository.Callback<NotificationPage> callback) {
        api.notifications(unreadOnly, before, limit).enqueue(new ResultCallback<>(callback, false));
    }

    /** Đánh dấu một thông báo đã đọc (đã đọc rồi cũng không lỗi). */
    public void markRead(long id, AuthRepository.Callback<Void> callback) {
        api.markNotificationRead(id).enqueue(new ResultCallback<>(callback, true));
    }

    /** Đánh dấu mọi thông báo chưa đọc là đã đọc. */
    public void markAllRead(AuthRepository.Callback<Void> callback) {
        api.markAllNotificationsRead().enqueue(new ResultCallback<>(callback, true));
    }

    /** Chấp nhận lời mời kết bạn trong cuộc trò chuyện {@code conversationId}: hai người thành bạn. 409 nếu lời mời không còn. */
    public void acceptFriend(long conversationId, AuthRepository.Callback<Conversation> callback) {
        api.acceptFriend(conversationId).enqueue(new ResultCallback<>(callback, false));
    }

    /** Từ chối lời mời kết bạn trong cuộc trò chuyện {@code conversationId}. */
    public void declineFriend(long conversationId, AuthRepository.Callback<Conversation> callback) {
        api.declineFriend(conversationId).enqueue(new ResultCallback<>(callback, false));
    }
}

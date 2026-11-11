package com.example.pairup.data;

import com.example.pairup.network.ApiClient;
import com.example.pairup.network.ApiModels.Conversation;
import com.example.pairup.network.ApiModels.EditMessageRequest;
import com.example.pairup.network.ApiModels.MarkReadRequest;
import com.example.pairup.network.ApiModels.MarkReadResponse;
import com.example.pairup.network.ApiModels.Message;
import com.example.pairup.network.ApiModels.MessagePage;
import com.example.pairup.network.PairUpApi;
import java.util.List;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;

/**
 * Tầng dữ liệu cho TIN NHẮN RIÊNG: danh sách cuộc trò chuyện, lịch sử tin, đã đọc, chặn. Phần REST; gửi và nhận tin theo thời gian thực
 * đi qua {@link ChatRealtime} (WebSocket).
 *
 * <p>Cùng quy ước với {@link AuthRepository}: gọi bất đồng bộ, kết quả về main thread, lỗi server đã đổi thành câu tiếng Việt.</p>
 */
public final class ChatRepository {

    private static final MediaType JPEG = MediaType.parse("image/jpeg");

    private final PairUpApi api;

    public ChatRepository() {
        this.api = ApiClient.get().api();
    }

    /** Các cuộc trò chuyện của mình, hoạt động mới nhất lên đầu. Cuộc trò chuyện với người lạ chưa có tin nào bị server ẩn. */
    public void conversations(AuthRepository.Callback<List<Conversation>> callback) {
        api.conversations().enqueue(new ResultCallback<>(callback, false));
    }

    /**
     * Một cuộc trò chuyện theo mã (để mở đoạn chat từ màn Thông báo với đủ tên, ảnh, trạng thái chặn). Server không có API lấy một cuộc, nên lọc từ danh sách;
     * không thấy (bị ẩn hoặc không thuộc về mình) thì báo lỗi.
     */
    public void conversation(long conversationId, AuthRepository.Callback<Conversation> callback) {
        api.conversations().enqueue(new ResultCallback<List<Conversation>>(new AuthRepository.Callback<List<Conversation>>() {
            @Override
            public void onSuccess(List<Conversation> data) {
                for (Conversation c : data) {
                    if (c.id == conversationId) {
                        callback.onSuccess(c);
                        return;
                    }
                }
                callback.onError("Không tìm thấy cuộc trò chuyện.");
            }

            @Override
            public void onError(String message) {
                callback.onError(message);
            }
        }, false));
    }

    /** Trang tin MỚI NHẤT của một cuộc trò chuyện (mới nhất trước). */
    public void latestMessages(long conversationId, int limit, AuthRepository.Callback<MessagePage> callback) {
        api.messages(conversationId, null, null, limit).enqueue(new ResultCallback<>(callback, false));
    }

    /** Trang tin CŨ HƠN tin {@code beforeId} (cuộn lên xem thêm), mới nhất trước. */
    public void messagesBefore(long conversationId, long beforeId, int limit, AuthRepository.Callback<MessagePage> callback) {
        api.messages(conversationId, beforeId, null, limit).enqueue(new ResultCallback<>(callback, false));
    }

    /** Các tin MỚI HƠN tin {@code afterId}, cũ nhất trước: dùng để LẤY BÙ tin đã lỡ khi mất kết nối. */
    public void messagesAfter(long conversationId, long afterId, int limit, AuthRepository.Callback<MessagePage> callback) {
        api.messages(conversationId, null, afterId, limit).enqueue(new ResultCallback<>(callback, false));
    }

    /** Báo đã đọc mọi tin của người kia có mã tới {@code upToMessageId}. Người kia nhận sự kiện READ. */
    public void markRead(long conversationId, long upToMessageId, AuthRepository.Callback<MarkReadResponse> callback) {
        api.markRead(conversationId, new MarkReadRequest(upToMessageId)).enqueue(new ResultCallback<>(callback, false));
    }

    /**
     * Gửi một tin ảnh ({@code jpeg} đã nén bởi {@link com.example.pairup.core.ImageCompressor}, dưới 2 MB). {@code clientMsgId} là mã app đặt để chống trùng: gửi lại khi lỗi
     * mạng thì dùng ĐÚNG mã cũ (server trả lại tin đã có, không tải ảnh lên lần nữa). Kết quả là tin vừa tạo.
     */
    public void sendImage(long conversationId, String clientMsgId, byte[] jpeg, AuthRepository.Callback<Message> callback) {
        MultipartBody.Part part = MultipartBody.Part.createFormData("file", "chat.jpg", RequestBody.create(jpeg, JPEG));
        api.sendChatImage(conversationId, clientMsgId, part).enqueue(new ResultCallback<>(callback, false));
    }

    /** Sửa một tin chữ của mình (server chỉ cho trong 15 phút). Kết quả là tin sau khi sửa. */
    public void editMessage(long conversationId, long messageId, String content, AuthRepository.Callback<Message> callback) {
        api.editMessage(conversationId, messageId, new EditMessageRequest(content)).enqueue(new ResultCallback<>(callback, false));
    }

    /** Thu hồi một tin của mình (chữ hoặc ảnh). Kết quả là tin ở dạng đã thu hồi. */
    public void deleteMessage(long conversationId, long messageId, AuthRepository.Callback<Message> callback) {
        api.deleteMessage(conversationId, messageId).enqueue(new ResultCallback<>(callback, false));
    }

    /** Gửi lời mời kết bạn; kết quả là tóm tắt cuộc trò chuyện với {@code friendStatus} mới (REQUEST_SENT, hoặc FRIENDS nếu người kia đã mời mình trước). */
    public void sendFriendRequest(long conversationId, AuthRepository.Callback<Conversation> callback) {
        api.sendFriendRequest(conversationId).enqueue(new ResultCallback<>(callback, false));
    }

    /** Chấp nhận lời mời của người kia (409 NO_PENDING_REQUEST nếu lời mời không còn). */
    public void acceptFriend(long conversationId, AuthRepository.Callback<Conversation> callback) {
        api.acceptFriend(conversationId).enqueue(new ResultCallback<>(callback, false));
    }

    /** Từ chối lời mời của người kia. */
    public void declineFriend(long conversationId, AuthRepository.Callback<Conversation> callback) {
        api.declineFriend(conversationId).enqueue(new ResultCallback<>(callback, false));
    }

    /** Hủy bạn; kết quả là tóm tắt cuộc trò chuyện với {@code friendStatus} mới (NONE). Lịch sử chat vẫn còn. */
    public void unfriend(long conversationId, AuthRepository.Callback<Conversation> callback) {
        api.unfriend(conversationId).enqueue(new ResultCallback<>(callback, false));
    }

    /** Chặn người kia trong cuộc trò chuyện này (chặn lặp lại vô hại). */
    public void block(long conversationId, AuthRepository.Callback<Void> callback) {
        api.block(conversationId).enqueue(new ResultCallback<>(callback, true));
    }

    /** Báo cáo người kia trong cuộc trò chuyện. Server chỉ lưu lại, không tự chặn và không báo cho người kia. */
    public void report(long conversationId, String reason, String description, AuthRepository.Callback<Void> callback) {
        api.report(new com.example.pairup.network.ApiModels.ReportRequest(conversationId, reason, description))
                .enqueue(new ResultCallback<>(callback, true));
    }

    /** Bỏ chặn (chưa chặn cũng không lỗi). */
    public void unblock(long conversationId, AuthRepository.Callback<Void> callback) {
        api.unblock(conversationId).enqueue(new ResultCallback<>(callback, true));
    }
}

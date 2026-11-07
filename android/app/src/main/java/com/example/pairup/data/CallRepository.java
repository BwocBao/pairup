package com.example.pairup.data;

import com.example.pairup.network.ApiClient;
import com.example.pairup.network.ApiModels;
import com.example.pairup.network.ApiModels.CallInfo;
import com.example.pairup.network.PairUpApi;

/**
 * Tầng dữ liệu cho cuộc gọi video: các lời gọi API lời mời (gọi, nhận, từ chối, kết thúc, hỏi trạng thái). Hình và tiếng đi thẳng giữa hai máy qua
 * SDK Agora, không qua đây.
 *
 * <p>Cùng quy ước với {@link AuthRepository}: gọi bất đồng bộ, kết quả về main thread, lỗi server đã đổi thành câu tiếng Việt kèm mã lỗi
 * ({@code onError(code, message)}), ví dụ NOT_FRIENDS, BLOCKED, ALREADY_IN_CALL, CALL_NOT_CONFIGURED, CALL_EXPIRED, CALL_NOT_RINGING.</p>
 */
public final class CallRepository {

    private final PairUpApi api;

    public CallRepository() {
        this.api = ApiClient.get().api();
    }

    public void start(long conversationId, AuthRepository.Callback<CallInfo> callback) {
        api.startCall(conversationId).enqueue(new ResultCallback<>(callback, false));
    }

    public void accept(String callId, AuthRepository.Callback<CallInfo> callback) {
        api.acceptCall(callId).enqueue(new ResultCallback<>(callback, false));
    }

    public void reject(String callId, AuthRepository.Callback<CallInfo> callback) {
        api.rejectCall(callId).enqueue(new ResultCallback<>(callback, false));
    }

    public void end(String callId, AuthRepository.Callback<CallInfo> callback) {
        api.endCall(callId).enqueue(new ResultCallback<>(callback, false));
    }

    public void get(String callId, AuthRepository.Callback<CallInfo> callback) {
        api.call(callId).enqueue(new ResultCallback<>(callback, false));
    }

    /**
     * Báo cho người kia mình bật hoặc tắt mic, camera ({@code PUT /api/calls/{id}/status}). Truyền null cho trường không đổi (phải có ít nhất một trường).
     * Hình và tiếng vẫn do Agora tắt, bật ở máy mình; lời gọi này chỉ để máy kia hiện "đã tắt mic, camera".
     */
    public void mediaStatus(String callId, Boolean mic, Boolean camera, AuthRepository.Callback<Void> callback) {
        // API trả 204 (không có nội dung): phải cho phép thân rỗng, nếu không thành công cũng bị coi là lỗi
        api.callMediaStatus(callId, new ApiModels.MediaStatusRequest(mic, camera)).enqueue(new ResultCallback<>(callback, true));
    }
}

package com.example.pairup.data;

import com.example.pairup.network.ApiClient;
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
}

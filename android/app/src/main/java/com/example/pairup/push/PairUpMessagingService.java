package com.example.pairup.push;

import android.util.Log;

import androidx.annotation.NonNull;

import com.example.pairup.data.ChatRealtime;
import com.example.pairup.network.ApiClient;
import com.example.pairup.network.ApiModels.CallInfo;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import retrofit2.Response;

/**
 * Nhận tin FCM từ server (tin dữ liệu) và biến thành thông báo. Chạy trên luồng nền của Firebase (được phép chặn mạng vài giây).
 *
 * <p>Server chỉ đẩy tin nhắn và kết bạn khi người nhận KHÔNG có kết nối WebSocket, nên bình thường app đang mở không nhận trùng. Phòng khi
 * tin tới đúng lúc app vừa mở và WebSocket đã nối, ta bỏ qua để màn hình đang hiện tự cập nhật (cuộc gọi đến hiện thành màn trả lời, không đổ chuông hai lần).
 * Riêng {@code CALL_CANCEL} luôn xử lý.</p>
 */
public class PairUpMessagingService extends FirebaseMessagingService {

    private static final String TAG = "PairUpFcm";

    @Override
    public void onNewToken(@NonNull String token) {
        PushTokens.send(token);
    }

    @Override
    public void onMessageReceived(@NonNull RemoteMessage remoteMessage) {
        PushMessage message = PushMessage.parse(remoteMessage.getData());
        if (message == null || !ApiClient.get().hasSession()) {
            return;     // loại tin app chưa biết, hoặc đã đăng xuất
        }
        // CALL_CANCEL luôn xử lý (gỡ chuông); mọi loại khác bỏ qua khi app đang hiện và WebSocket đang nối vì màn hình đã tự nhận qua WebSocket
        if (!PushMessage.CALL_CANCEL.equals(message.type()) && appIsShowingLive()) {
            return;
        }
        if (PushMessage.CALL_INVITE.equals(message.type()) && !stillRinging(message)) {
            return;
        }
        new PushNotifier(this).show(message);
    }

    /** App đang hiện trên màn hình và WebSocket đang nối: mọi thứ tới qua WebSocket rồi. */
    private static boolean appIsShowingLive() {
        ChatRealtime realtime = ChatRealtime.get();
        return realtime != null && realtime.isAppVisible() && realtime.isConnected();
    }

    /**
     * Tin cuộc gọi có thể tới muộn (máy ngủ, mạng chậm): hết hạn rồi hoặc server báo không còn đổ chuông thì không hiện chuông. Không hỏi
     * được server (mất mạng) thì vẫn hiện, vì bỏ lỡ một cuộc gọi thật tệ hơn hiện nhầm một chuông.
     */
    private boolean stillRinging(PushMessage message) {
        long expires = message.expiresAtMillis();
        if (expires > 0 && expires <= System.currentTimeMillis()) {
            return false;
        }
        if (message.callId().isEmpty()) {
            return true;
        }
        try {
            Response<CallInfo> response = ApiClient.get().api().call(message.callId()).execute();
            if (response.isSuccessful() && response.body() != null) {
                return "RINGING".equals(response.body().status);
            }
            // 404 (không thuộc về mình) và các lỗi khác: không có lý do hiện chuông nếu server nói rõ không có cuộc gọi
            return response.code() != 404;
        } catch (Exception e) {
            Log.w(TAG, "không hỏi được trạng thái cuộc gọi, vẫn hiện chuông", e);
            return true;
        }
    }
}

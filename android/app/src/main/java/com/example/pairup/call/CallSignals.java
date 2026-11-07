package com.example.pairup.call;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.example.pairup.network.ApiModels.CallEvent;
import com.example.pairup.network.ApiModels.CallInfo;
import com.example.pairup.network.ApiModels.Peer;
import java.time.Instant;

/**
 * Áp một sự kiện cuộc gọi của server ({@code /user/queue/call}, hoặc kết quả hỏi lại {@code GET /api/calls/{id}}) lên {@link CallState}.
 *
 * <p>Là hàm thuần, không đụng Android: mọi quy tắc "sự kiện này làm cuộc gọi chuyển sang đâu" nằm ở đây để kiểm thử bằng JUnit. {@link CallController}
 * chỉ lo việc phụ (đổ chuông, vào phòng Agora, gọi API) khi thấy giai đoạn đổi.</p>
 *
 * <p>Nguyên tắc: sự kiện của một cuộc gọi KHÁC cuộc đang theo dõi thì bỏ qua; cuộc đã kết thúc hoặc chưa có thì chỉ {@code INVITE} mới có tác dụng
 * (các sự kiện đến muộn, đến hai lần, hoặc do chính mình vừa bấm đều vô hại).</p>
 */
public final class CallSignals {

    public static final String INVITE = "INVITE";
    public static final String ACCEPTED = "ACCEPTED";
    public static final String REJECTED = "REJECTED";
    public static final String CANCELLED = "CANCELLED";
    public static final String EXPIRED = "EXPIRED";
    public static final String ENDED = "ENDED";
    public static final String PEER_MEDIA = "PEER_MEDIA";

    private CallSignals() {
    }

    /** Áp {@code event} lên {@code state} (sửa tại chỗ). Trả true nếu trạng thái có đổi. */
    public static boolean apply(@NonNull CallState state, @Nullable CallEvent event, long nowMillis) {
        if (event == null || event.type == null || event.callId == null) {
            return false;
        }
        if (INVITE.equals(event.type)) {
            return invite(state, event);
        }
        if (!state.isActive() || !event.callId.equals(state.callId)) {
            return false;
        }
        CallState.Phase phase = state.phase;
        switch (event.type) {
            case ACCEPTED:
                if (phase == CallState.Phase.OUTGOING && event.agora != null) {
                    state.credentials = event.agora;
                    state.acceptedAtMillis = nowMillis;
                    state.phase = CallState.Phase.CONNECTED;
                    return true;
                }
                if (phase == CallState.Phase.INCOMING && event.agora == null) {
                    // Một máy KHÁC của cùng tài khoản đã nhận (máy nhận thật thì ACCEPTED không có agora ở bên người được gọi): tắt chuông máy này
                    state.end(CallState.EndReason.ENDED, null);
                    return true;
                }
                return false;
            case REJECTED:
            case EXPIRED:
                state.end(phase == CallState.Phase.OUTGOING ? CallState.EndReason.UNAVAILABLE
                        : phase == CallState.Phase.INCOMING ? CallState.EndReason.MISSED : CallState.EndReason.ENDED, null);
                return true;
            case CANCELLED:
                state.end(phase == CallState.Phase.INCOMING ? CallState.EndReason.MISSED : CallState.EndReason.ENDED, null);
                return true;
            case ENDED:
                state.end(CallState.EndReason.ENDED, null);
                return true;
            case PEER_MEDIA:
                // chỉ có nghĩa khi đã nói chuyện; sự kiện mang trạng thái ĐẦY ĐỦ của người kia nên ghi đè cả hai
                return phase == CallState.Phase.CONNECTED && setPeerMedia(state, event.mic, event.camera);
            default:
                return false;
        }
    }

    /** Ghi mic, camera của người kia; trả true nếu có gì đổi (sự kiện lặp lại thì không cần vẽ lại). */
    public static boolean setPeerMedia(@NonNull CallState state, @Nullable Boolean mic, @Nullable Boolean camera) {
        if (java.util.Objects.equals(state.peerMic, mic) && java.util.Objects.equals(state.peerCamera, camera)) {
            return false;
        }
        state.peerMic = mic;
        state.peerCamera = camera;
        return true;
    }

    private static boolean invite(CallState state, CallEvent event) {
        if (state.isActive()) {
            return false;   // đang bận cuộc khác (server đã báo BUSY cho người gọi) hoặc chính cuộc này tới hai lần (WebSocket và FCM)
        }
        Peer peer = event.peer;
        state.begin(CallState.Phase.INCOMING, event.callId, event.conversationId,
                peer == null ? 0 : peer.id, peer == null || peer.displayName == null ? "" : peer.displayName,
                peer == null ? null : peer.avatarUrl, parseMillis(event.expiresAt));
        return true;
    }

    /**
     * Đổi kết quả hỏi lại {@code GET /api/calls/{id}} thành một sự kiện để áp lên trạng thái (dùng khi nối lại mạng hoặc quá hạn đổ chuông mà không thấy sự kiện).
     * Trả null nếu cuộc gọi vẫn đang đổ chuông (không có gì để áp). BUSY được coi như bị từ chối.
     */
    @Nullable
    public static CallEvent fromInfo(@Nullable CallInfo info) {
        if (info == null || info.status == null) {
            return null;
        }
        String type;
        switch (info.status) {
            case "ACCEPTED":
                type = ACCEPTED;
                break;
            case "REJECTED":
            case "BUSY":
                type = REJECTED;
                break;
            case "CANCELLED":
                type = CANCELLED;
                break;
            case "EXPIRED":
                type = EXPIRED;
                break;
            case "ENDED":
                type = ENDED;
                break;
            default:
                return null;
        }
        CallEvent event = new CallEvent();
        event.type = type;
        event.callId = info.callId;
        event.conversationId = info.conversationId;
        event.peer = info.peer;
        event.expiresAt = info.expiresAt;
        event.durationSeconds = info.durationSeconds;
        event.agora = info.agora;
        return event;
    }

    /** Thời điểm ISO-8601 (ví dụ {@code 2026-11-01T09:31:00Z}) thành mili giây; 0 nếu rỗng hoặc hỏng. */
    public static long parseMillis(@Nullable String iso) {
        if (iso == null || iso.isEmpty()) {
            return 0;
        }
        try {
            return Instant.parse(iso).toEpochMilli();
        } catch (RuntimeException e) {
            return 0;
        }
    }
}

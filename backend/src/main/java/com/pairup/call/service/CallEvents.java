package com.pairup.call.service;

import java.time.Instant;
import java.util.UUID;

/**
 * Các sự kiện NỘI BỘ mà CallService phát ra khi một cuộc gọi đổi trạng thái. CallEventPublisher nghe chúng SAU KHI giao dịch commit rồi
 * mới đẩy xuống app (WebSocket và thông báo đẩy FCM), nên không bao giờ báo một việc mà database không có.
 */
public final class CallEvents {

    private CallEvents() {
    }

    /** Có cuộc gọi mới đang đổ chuông tới {@code calleeId}. */
    public record Invited(UUID callId, Long conversationId, Long callerId, Long calleeId, Instant expiresAt) {
    }

    /** Người nhận đã nhận. {@code callerCredentials} là thông tin vào phòng của NGƯỜI GỌI (người nhận lấy của mình ngay trong kết quả API nhận). */
    public record Accepted(UUID callId, Long conversationId, Long callerId, Long calleeId, RtcCredentials callerCredentials) {
    }

    /**
     * {@code fromUserId} vừa bật hoặc tắt mic, camera trong cuộc gọi; báo cho {@code notifyUserId} (người kia). {@code mic}, {@code camera} là trạng thái ĐẦY ĐỦ hiện tại
     * của {@code fromUserId} (null = người đó chưa báo lần nào).
     */
    public record PeerMedia(UUID callId, Long conversationId, Long fromUserId, Long notifyUserId, Boolean mic, Boolean camera) {
    }

    /**
     * Cuộc gọi đã đóng. {@code type} là một trong REJECTED, CANCELLED, EXPIRED, ENDED. {@code durationSeconds} chỉ có ở ENDED.
     */
    public record Closed(String type, UUID callId, Long conversationId, Long callerId, Long calleeId, Integer durationSeconds) {
    }
}

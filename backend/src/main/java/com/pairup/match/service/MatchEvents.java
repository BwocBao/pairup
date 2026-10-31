package com.pairup.match.service;

import com.pairup.call.service.RtcCredentials;
import java.time.Instant;
import java.util.UUID;

/**
 * Các sự kiện NỘI BỘ của ghép cặp. MatchEventPublisher nghe chúng SAU KHI giao dịch commit rồi mới đẩy xuống app qua WebSocket,
 * nên không bao giờ báo một việc mà database không có (cùng cách với cuộc gọi).
 */
public final class MatchEvents {

    private MatchEvents() {
    }

    /** Hai người vừa được ghép. Mỗi người nhận thông tin vào phòng gọi của RIÊNG mình (token ký theo uid của họ). */
    public record Found(UUID sessionId, Long userAId, Long userBId, String topic, Long conversationId, Instant startedAt,
                        RtcCredentials credentialsA, RtcCredentials credentialsB) {
    }

    /**
     * Buổi vừa kết thúc. {@code endedBy} là người bấm (END, NEXT); null khi do server kết thúc (DISCONNECT).
     * Cả hai người đều nhận sự kiện (người bấm cũng nhận, để máy khác của họ biết).
     */
    public record Ended(UUID sessionId, String reason, Long endedBy, Long userAId, Long userBId, int durationSeconds, Long conversationId) {
    }

    /** Người {@code userId} vừa báo mic / camera; {@code notifyUserId} là người kia. {@code mic}, {@code camera} là trạng thái ĐẦY ĐỦ hiện tại của {@code userId} (null = chưa báo). */
    public record PeerMedia(UUID sessionId, Long userId, Long notifyUserId, Boolean mic, Boolean camera) {
    }

    /** Người {@code userId} mất kết nối (PEER_DISCONNECTED) hoặc đã quay lại (PEER_RECONNECTED); {@code notifyUserId} là người kia, người cần biết. */
    public record PeerPresence(String type, UUID sessionId, Long userId, Long notifyUserId) {
    }
}

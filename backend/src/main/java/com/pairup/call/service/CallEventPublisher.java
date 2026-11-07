package com.pairup.call.service;

import com.pairup.call.dto.CallEvent;
import com.pairup.call.dto.RtcCredentialsResponse;
import com.pairup.call.service.CallEvents.Accepted;
import com.pairup.call.service.CallEvents.Closed;
import com.pairup.call.service.CallEvents.Invited;
import com.pairup.call.service.CallEvents.PeerMedia;
import com.pairup.chat.dto.PeerResponse;
import com.pairup.push.service.PushService;
import com.pairup.user.entity.User;
import com.pairup.user.repository.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Đẩy sự kiện cuộc gọi xuống app, SAU KHI giao dịch đã commit (cùng cách với tin nhắn và kết bạn): giao dịch bị hủy thì không có gì được đẩy.
 * Hai đường:
 *  - WebSocket, kênh riêng /user/queue/call: cho app đang mở.
 *  - Thông báo đẩy FCM (tin dữ liệu ưu tiên cao): cho app tắt hoặc ở nền. CALL_INVITE để dựng màn cuộc gọi đến; CALL_CANCEL để TẮT chuông
 *    khi người gọi hủy hoặc hết hạn (nếu không, máy ở nền cứ đổ chuông tiếp sau khi cuộc gọi đã mất).
 *    Đường FCM luôn đi KÈM đường WebSocket (app đang mở có thể nhận cả hai): app chống trùng theo callId.
 *
 * AI NHẬN GÌ
 *   INVITE     -> người được gọi (WebSocket + FCM CALL_INVITE)
 *   ACCEPTED   -> người gọi (kèm token vào phòng) và người được gọi (không kèm token; máy khác của họ đang mở app biết để tắt chuông)
 *   REJECTED, CANCELLED, EXPIRED, ENDED -> cả hai người
 *   PEER_MEDIA -> người kia của người vừa bật hoặc tắt mic, camera (chỉ WebSocket)
 *   FCM CALL_CANCEL tới người được gọi khi cuộc gọi không còn đổ chuông vì: CANCELLED, EXPIRED, REJECTED (từ chối trên một máy) hoặc ACCEPTED (nhận trên một máy).
 *   Hai trường hợp sau dành cho người dùng đăng nhập trên NHIỀU máy: máy còn lại đang tắt app (chỉ nhận FCM) sẽ không bị đổ chuông tiếp.
 *
 * Người nhận offline thì không nhận được WebSocket; app lấy lại trạng thái bằng GET /api/calls/{id}. Lỗi đẩy chỉ ghi log, không làm hỏng cuộc gọi.
 */
@Component
public class CallEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(CallEventPublisher.class);
    private static final String QUEUE = "/queue/call";

    private final SimpMessagingTemplate messaging;
    private final UserRepository users;
    private final PushService push;

    public CallEventPublisher(SimpMessagingTemplate messaging, UserRepository users, PushService push) {
        this.messaging = messaging;
        this.users = users;
        this.push = push;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onInvited(Invited e) {
        PeerResponse caller = peer(e.callerId());
        ws(e.calleeId(), new CallEvent("INVITE", e.callId(), e.conversationId(), caller, e.expiresAt(), null, null, null, null));
        // giao muộn quá hạn đổ chuông thì vô nghĩa: để FCM bỏ tin sau đúng thời gian còn lại
        Duration ttl = Duration.between(Instant.now(), e.expiresAt());
        push.sendToUser(e.calleeId(), Map.of(
                "type", "CALL_INVITE",
                "callId", e.callId().toString(),
                "conversationId", String.valueOf(e.conversationId()),
                "callerId", String.valueOf(caller.id()),
                "callerName", caller.displayName(),
                "callerAvatar", caller.avatarUrl() == null ? "" : caller.avatarUrl(),
                "expiresAt", e.expiresAt().toString()), true, ttl.isNegative() || ttl.isZero() ? Duration.ofSeconds(1) : ttl);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onAccepted(Accepted e) {
        ws(e.callerId(), new CallEvent("ACCEPTED", e.callId(), e.conversationId(), peer(e.calleeId()), null, null,
                RtcCredentialsResponse.of(e.callerCredentials()), null, null));
        ws(e.calleeId(), new CallEvent("ACCEPTED", e.callId(), e.conversationId(), peer(e.callerId()), null, null, null, null, null));
        stopRinging(e.calleeId(), e.callId());   // người nhận có thể có máy thứ hai (app tắt) vẫn đang đổ chuông
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onClosed(Closed e) {
        ws(e.callerId(), new CallEvent(e.type(), e.callId(), e.conversationId(), peer(e.calleeId()), null, e.durationSeconds(), null, null, null));
        ws(e.calleeId(), new CallEvent(e.type(), e.callId(), e.conversationId(), peer(e.callerId()), null, e.durationSeconds(), null, null, null));
        // CANCELLED, EXPIRED: cuộc gọi mất. REJECTED: người nhận từ chối trên một máy, máy kia của họ không được đổ chuông tiếp. ENDED thì đã nhận từ trước.
        if ("CANCELLED".equals(e.type()) || "EXPIRED".equals(e.type()) || "REJECTED".equals(e.type())) {
            stopRinging(e.calleeId(), e.callId());
        }
    }

    /** Người kia bật hoặc tắt mic, camera: chỉ báo qua WebSocket cho người kia (mọi máy của họ), người vừa bấm không nhận lại. Không đẩy FCM (chỉ có ý nghĩa khi đang mở màn gọi). */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onPeerMedia(PeerMedia e) {
        ws(e.notifyUserId(), new CallEvent("PEER_MEDIA", e.callId(), e.conversationId(), peer(e.fromUserId()), null, null, null, e.mic(), e.camera()));
    }

    /**
     * Báo mọi máy đăng ký của người được gọi TẮT CHUÔNG cuộc {@code callId} (FCM CALL_CANCEL, app chỉ gỡ thông báo cuộc gọi đến theo callId).
     * Máy vừa nhận hoặc từ chối cũng nhận tin này (server không biết máy nào đã bấm) nhưng vô hại: thông báo đó đã gỡ rồi. Không có máy đăng ký thì không làm gì.
     */
    private void stopRinging(Long calleeId, UUID callId) {
        push.sendToUser(calleeId, Map.of("type", "CALL_CANCEL", "callId", callId.toString()), true, Duration.ofSeconds(60));
    }

    /** Thông tin hiển thị của người dùng {@code id} (tên, ảnh); người đã bị xóa thì hiện "Người dùng". */
    private PeerResponse peer(Long id) {
        User u = users.findById(id).orElse(null);
        return u == null ? new PeerResponse(id, "Người dùng", null) : new PeerResponse(u.getId(), u.getDisplayName(), u.getAvatarUrl());
    }

    private void ws(Long userId, CallEvent event) {
        try {
            messaging.convertAndSendToUser(String.valueOf(userId), QUEUE, event);
        } catch (RuntimeException ex) {
            log.warn("Không đẩy được sự kiện {} cuộc gọi {} cho người dùng {}: {}", event.type(), event.callId(), userId, ex.toString());
        }
    }
}

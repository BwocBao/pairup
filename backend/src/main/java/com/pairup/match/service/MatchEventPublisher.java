package com.pairup.match.service;

import com.pairup.call.dto.RtcCredentialsResponse;
import com.pairup.chat.dto.PeerResponse;
import com.pairup.match.dto.MatchEvent;
import com.pairup.match.dto.MatchSessionResponse;
import com.pairup.match.dto.SessionEvent;
import com.pairup.user.entity.User;
import com.pairup.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Đẩy sự kiện ghép cặp xuống app SAU KHI giao dịch commit (giao dịch bị hủy thì không có gì được đẩy). Chỉ qua WebSocket, vì cả hai người đang
 * mở app (đang chờ ghép hoặc đang trong buổi); ai lỡ sự kiện thì hỏi lại bằng GET /api/match/current.
 *   /user/queue/match   : MATCH_FOUND (mỗi người nhận thông tin vào phòng của riêng mình)
 *   /user/queue/session : PEER_DISCONNECTED, PEER_RECONNECTED, PEER_MEDIA (người kia bật/tắt mic hoặc camera), SESSION_ENDED
 */
@Component
public class MatchEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(MatchEventPublisher.class);

    private final SimpMessagingTemplate messaging;
    private final UserRepository users;

    public MatchEventPublisher(SimpMessagingTemplate messaging, UserRepository users) {
        this.messaging = messaging;
        this.users = users;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onFound(MatchEvents.Found e) {
        send(e.userAId(), "/queue/match", new MatchEvent("MATCH_FOUND", session(e, e.userBId(), e.credentialsA())));
        send(e.userBId(), "/queue/match", new MatchEvent("MATCH_FOUND", session(e, e.userAId(), e.credentialsB())));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onEnded(MatchEvents.Ended e) {
        for (Long user : new Long[] {e.userAId(), e.userBId()}) {
            boolean byPeer = e.endedBy() != null && !e.endedBy().equals(user);
            send(user, "/queue/session", new SessionEvent("SESSION_ENDED", e.sessionId(), e.reason(), byPeer, e.durationSeconds(), e.conversationId(), null, null));
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onPresence(MatchEvents.PeerPresence e) {
        send(e.notifyUserId(), "/queue/session", new SessionEvent(e.type(), e.sessionId(), null, null, null, null, null, null));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onMedia(MatchEvents.PeerMedia e) {
        send(e.notifyUserId(), "/queue/session", new SessionEvent("PEER_MEDIA", e.sessionId(), null, null, null, null, e.mic(), e.camera()));
    }

    private MatchSessionResponse session(MatchEvents.Found e, Long peerId, com.pairup.call.service.RtcCredentials mine) {
        User peer = users.findById(peerId).orElse(null);
        PeerResponse dto = peer == null ? new PeerResponse(peerId, "Người dùng", null)
                : new PeerResponse(peer.getId(), peer.getDisplayName(), peer.getAvatarUrl());
        return new MatchSessionResponse(e.sessionId(), "ACTIVE", e.topic(), dto, e.conversationId(), e.startedAt(), RtcCredentialsResponse.of(mine), null, null);
    }

    private void send(Long userId, String destination, Object payload) {
        try {
            messaging.convertAndSendToUser(String.valueOf(userId), destination, payload);
        } catch (RuntimeException ex) {
            log.warn("Không đẩy được sự kiện ghép cặp {} cho người dùng {}: {}", destination, userId, ex.toString());
        }
    }
}

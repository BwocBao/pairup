package com.pairup.match.service;

import com.pairup.match.entity.MatchSession;
import com.pairup.match.repository.MatchSessionRepository;
import com.pairup.realtime.service.WebSocketSessionRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * THEO DÕI MẤT KẾT NỐI trong các buổi đang diễn ra. "Online" = người đó còn ít nhất một kết nối WebSocket (WebSocketSessionRegistry).
 * Mỗi lượt quét, với từng người trong từng buổi ACTIVE:
 *  - Vừa thấy mất kết nối: báo người kia PEER_DISCONNECTED (app hiện "đang chờ bạn ấy quay lại").
 *  - Đã quay lại: báo người kia PEER_RECONNECTED.
 *  - Mất kết nối quá pairup.match.session-offline-grace: kết thúc buổi (lý do DISCONNECT), tính thời lượng tới lúc họ mất kết nối.
 * Trạng thái theo dõi nằm trong RAM của bản server này: chạy nhiều bản server thì mỗi bản chỉ thấy kết nối của chính nó (ghi chú ở docs/websocket.md).
 */
@Component
public class MatchPresence {

    /** Lúc bắt đầu mất kết nối của một người trong một buổi. */
    private final Map<String, Instant> offlineSince = new ConcurrentHashMap<>();

    private final MatchSessionRepository matches;
    private final MatchSessionService sessionService;
    private final WebSocketSessionRegistry registry;
    private final ApplicationEventPublisher events;

    @Value("${pairup.match.session-offline-grace:PT30S}") private Duration grace;

    public MatchPresence(MatchSessionRepository matches, MatchSessionService sessionService, WebSocketSessionRegistry registry,
                         ApplicationEventPublisher events) {
        this.matches = matches;
        this.sessionService = sessionService;
        this.registry = registry;
        this.events = events;
    }

    /** Một lượt quét. Trả số buổi đã bị kết thúc vì mất kết nối. */
    public int sweep() {
        Instant now = Instant.now();
        List<MatchSession> active = matches.findAllActive();
        offlineSince.keySet().removeIf(k -> active.stream().noneMatch(s -> k.startsWith(s.getId() + "/")));
        int ended = 0;
        for (MatchSession s : active) {
            boolean endedNow = false;
            for (Long user : new Long[] {s.getUserAId(), s.getUserBId()}) {
                String key = s.getId() + "/" + user;
                Long other = s.peerOf(user);
                if (registry.isOnline(user)) {
                    if (offlineSince.remove(key) != null) {
                        events.publishEvent(new MatchEvents.PeerPresence("PEER_RECONNECTED", s.getId(), user, other));
                    }
                } else {
                    Instant since = offlineSince.putIfAbsent(key, now);
                    if (since == null) {
                        events.publishEvent(new MatchEvents.PeerPresence("PEER_DISCONNECTED", s.getId(), user, other));
                    } else if (!endedNow && Duration.between(since, now).compareTo(grace) >= 0) {
                        endedNow = sessionService.endDisconnected(s.getId(), since);
                        if (endedNow) {
                            ended++;
                        }
                    }
                }
            }
        }
        return ended;
    }
}

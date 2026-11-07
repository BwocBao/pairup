package com.pairup.match.service;

import com.pairup.match.entity.MatchQueueEntry;
import com.pairup.match.repository.MatchQueueRepository;
import com.pairup.realtime.service.WebSocketSessionRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * BƯỚC 2 của ghép cặp: TÌM người cho một người đang chờ, rồi nhờ {@link MatchPairer} chốt. Lớp này KHÔNG có giao dịch bao ngoài: truy vấn tìm ứng viên
 * chỉ đọc, không khóa nên nhiều người tìm cùng lúc không cản nhau; mỗi lần chốt là một giao dịch ngắn riêng.
 *
 * Chạy ở hai nơi: ngay sau khi một người bấm tìm ({@link #tryMatch}, để ghép tức thì khi đã có người chờ) và định kỳ ({@link #sweep}, để ghép các
 * người chờ mà lúc vào chưa có ai hợp: chủ đề được nới sau pairup.match.topic-relax-seconds giây, hoặc có người mới vào mà họ không đụng tới).
 * Lượt quét còn dọn hàng đợi: người chờ mà mất kết nối WebSocket quá pairup.match.queue-offline-grace thì bị rút khỏi hàng
 * đợi (không để một người đã đóng app làm "ma" chặn người khác).
 */
@Component
public class MatchMaker {

    private static final Logger log = LoggerFactory.getLogger(MatchMaker.class);

    private final MatchQueueRepository queue;
    private final MatchPairer pairer;
    private final MatchQueueService queueService;
    private final WebSocketSessionRegistry registry;

    /** Lúc lượt quét đầu tiên thấy người này mất kết nối (xóa khi họ online lại hoặc rời hàng đợi). Chỉ nằm trong RAM của bản server này. */
    private final Map<Long, Instant> offlineSince = new ConcurrentHashMap<>();

    @Value("${pairup.match.topic-relax-seconds:12}") private int topicRelaxSeconds;
    @Value("${pairup.match.queue-offline-grace:PT10S}") private Duration queueOfflineGrace;
    @Value("${pairup.match.allow-rematch:false}") private boolean allowRematch;

    public MatchMaker(MatchQueueRepository queue, MatchPairer pairer, MatchQueueService queueService, WebSocketSessionRegistry registry) {
        this.queue = queue;
        this.pairer = pairer;
        this.queueService = queueService;
        this.registry = registry;
    }

    /** Tìm người cho {@code me}; thử từng ứng viên theo thứ tự ưu tiên cho tới khi chốt được một cặp. Trả true nếu đã ghép. */
    public boolean tryMatch(Long me) {
        MatchQueueEntry mine = queue.findByUserId(me).orElse(null);
        if (mine == null) {
            return false; // đã được ghép bởi lượt tìm khác, hoặc đã hủy
        }
        Instant relaxBefore = Instant.now().minusSeconds(topicRelaxSeconds);
        List<Long> candidates = queue.findCandidates(me, mine.getLevelGroup(), mine.isMatchSame(), mine.isMatchLower(), mine.isMatchHigher(),
                String.join(",", mine.getTopics()), mine.getEnqueuedAt(), relaxBefore, allowRematch);
        for (Long other : candidates) {
            if (pairer.pair(me, other)) {
                return true;
            }
            if (!queue.existsByUserId(me)) {
                return false; // chính mình vừa bị người khác chốt mất trong lúc thử
            }
        }
        return false;
    }

    /** Một lượt quét: dọn người chờ mất kết nối, rồi thử ghép cho từng người còn chờ (chờ lâu nhất trước). Trả số cặp đã ghép. */
    public int sweep() {
        Instant now = Instant.now();
        List<Long> waiting = queue.waitingUserIds();
        offlineSince.keySet().retainAll(waiting);
        int paired = 0;
        for (Long userId : waiting) {
            if (registry.isOnline(userId)) {
                offlineSince.remove(userId);
            } else {
                Instant since = offlineSince.computeIfAbsent(userId, id -> now);
                if (Duration.between(since, now).compareTo(queueOfflineGrace) >= 0) {
                    if (queueService.leave(userId, MatchQueueService.Exit.DISCONNECTED)) {
                        log.info("Người dùng {} mất kết nối quá lâu khi đang chờ ghép, đã rút khỏi hàng đợi", userId);
                    }
                    offlineSince.remove(userId);
                    continue;
                }
            }
            if (tryMatch(userId)) {
                paired++;
            }
        }
        return paired;
    }
}

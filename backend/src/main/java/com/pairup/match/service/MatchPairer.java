package com.pairup.match.service;

import com.pairup.activity.UserActivity;
import com.pairup.call.repository.CallSessionRepository;
import com.pairup.call.service.RtcTokenProvider;
import com.pairup.chat.service.ConversationService;
import com.pairup.match.entity.MatchQueueEntry;
import com.pairup.match.repository.MatchQueueRepository;
import com.pairup.match.repository.MatchSessionRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * BƯỚC 3 của ghép cặp: CHỐT một cặp. Một giao dịch ngắn, làm trọn gói hoặc không làm gì:
 *  1. Giữ khóa người dùng của cả hai (theo mã tăng dần) để không ai chen một cuộc gọi bạn vào giữa.
 *  2. Khóa hai dòng hàng đợi theo mã tăng dần (SELECT ... FOR UPDATE) rồi KIỂM LẠI: thiếu một dòng nghĩa là người đó vừa bị ghép với người khác
 *     (hoặc vừa hủy), bỏ cặp này, trả false để người gọi thử ứng viên kế tiếp.
 *  3. Tạo buổi (match_session), phòng gọi (call_session, kind RANDOM, tên phòng riêng) và cuộc trò chuyện của hai người (để nhắn tin ngay trong lúc gọi), xóa cả hai dòng hàng đợi.
 *  4. Ký token cho từng người, phát sự kiện Found; sau khi commit hai người cùng nhận MATCH_FOUND.
 *
 * Nhiều người cùng chốt một người: người khóa được dòng trước thắng, người sau thấy thiếu dòng nên bỏ. Hai cặp khóa theo cùng thứ tự mã
 * nên không bế tắc. Kết quả: mỗi người nằm trong nhiều nhất MỘT buổi, dù có bao nhiêu lượt tìm chạy cùng lúc.
 */
@Component
public class MatchPairer {

    private final MatchQueueRepository queue;
    private final MatchSessionRepository sessions;
    private final CallSessionRepository callSessions;
    private final UserActivity activity;
    private final RtcTokenProvider tokens;
    private final ConversationService conversationService;
    private final ApplicationEventPublisher events;

    public MatchPairer(MatchQueueRepository queue, MatchSessionRepository sessions, CallSessionRepository callSessions, UserActivity activity,
                       RtcTokenProvider tokens, ConversationService conversationService, ApplicationEventPublisher events) {
        this.queue = queue;
        this.sessions = sessions;
        this.callSessions = callSessions;
        this.activity = activity;
        this.tokens = tokens;
        this.conversationService = conversationService;
        this.events = events;
    }

    /** Chốt cặp {@code x} và {@code y}. Trả true nếu đã tạo buổi, false nếu một trong hai không còn chờ (đã bị ghép hoặc đã hủy). */
    @Transactional
    public boolean pair(Long x, Long y) {
        Long a = Math.min(x, y);
        Long b = Math.max(x, y);
        activity.lockBoth(a, b);
        List<MatchQueueEntry> rows = queue.lockBoth(a, b);
        if (rows.size() < 2) {
            return false;
        }
        MatchQueueEntry rowA = rows.get(0);
        MatchQueueEntry rowB = rows.get(1);

        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        UUID sessionId = UUID.randomUUID();
        String topic = MatchTopics.firstCommon(rowA.getTopics(), rowB.getTopics());
        String channel = "pu" + sessionId.toString().replace("-", "");

        sessions.insertActive(sessionId, a, b, a + ":" + b, topic, now);
        callSessions.openForMatch(UUID.randomUUID(), sessionId, channel, now);
        // cuộc trò chuyện của hai người có NGAY BÂY GIỜ: chat trong lúc gọi chính là chat riêng này (ẩn khỏi danh sách tới khi có tin, xem V11)
        Long conversationId = conversationService.openBetween(a, b);
        queue.dequeueBoth(a, b, now);   // ghi luôn nhật ký hàng đợi (kết cục MATCHED) để đo thời gian chờ
        events.publishEvent(new MatchEvents.Found(sessionId, a, b, topic, conversationId, now, tokens.issue(channel, a), tokens.issue(channel, b)));
        return true;
    }
}

package com.pairup.match.service;

import com.pairup.activity.UserActivity;
import com.pairup.call.dto.RtcCredentialsResponse;
import com.pairup.call.entity.CallSession;
import com.pairup.call.repository.CallSessionRepository;
import com.pairup.call.service.RtcTokenProvider;
import com.pairup.chat.dto.PeerResponse;
import com.pairup.chat.service.ConversationService;
import com.pairup.chat.service.UserBlockedEvent;
import com.pairup.common.error.ApiException;
import com.pairup.match.dto.MatchSessionResponse;
import com.pairup.match.dto.MatchStateResponse;
import com.pairup.match.dto.SessionSummaryResponse;
import com.pairup.match.entity.MatchQueueEntry;
import com.pairup.match.entity.MatchSession;
import com.pairup.match.repository.MatchQueueRepository;
import com.pairup.match.repository.MatchSessionRepository;
import com.pairup.progress.service.PracticeService;
import com.pairup.progress.service.PracticeService.Kind;
import com.pairup.progress.service.PracticeService.Practice;
import com.pairup.user.entity.User;
import com.pairup.user.repository.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Một buổi luyện với người lạ đang diễn ra hoặc vừa kết thúc: xem trạng thái, kết thúc, và các trường hợp server tự kết thúc.
 *
 * KẾT THÚC là MỘT câu UPDATE có điều kiện "chỉ khi còn ACTIVE" (xem MatchSessionRepository.end): hai người cùng bấm, hoặc một người bấm đúng lúc
 * người kia rớt mạng, thì đúng một bên thắng. Chỉ người thắng mới: đóng phòng gọi, mở cuộc trò chuyện của hai người (để "Lưu bạn luyện", nhắn tin,
 * chặn), ghi phút luyện cho CẢ HAI (PracticeService, dưới 30 giây không tính) và phát sự kiện. Người thua nhận lại kết quả cuối (bấm lặp lại vô hại).
 */
@Service
public class MatchSessionService {

    public static final String END = "END";
    public static final String NEXT = "NEXT";
    public static final String DISCONNECT = "DISCONNECT";
    /** Buổi bị kết thúc vì admin khóa tài khoản của một trong hai người. */
    public static final String BANNED = "BANNED";

    private final MatchSessionRepository matches;
    private final MatchQueueRepository queue;
    private final CallSessionRepository callSessions;
    private final ConversationService conversationService;
    private final PracticeService practice;
    private final UserRepository users;
    private final RtcTokenProvider tokens;
    private final UserActivity activity;
    private final ApplicationEventPublisher events;

    public MatchSessionService(MatchSessionRepository matches, MatchQueueRepository queue, CallSessionRepository callSessions,
                               ConversationService conversationService, PracticeService practice, UserRepository users,
                               RtcTokenProvider tokens, UserActivity activity, ApplicationEventPublisher events) {
        this.matches = matches;
        this.queue = queue;
        this.callSessions = callSessions;
        this.conversationService = conversationService;
        this.practice = practice;
        this.users = users;
        this.tokens = tokens;
        this.activity = activity;
        this.events = events;
    }

    // ------------------------------------------------------------------ xem

    /** Trạng thái của {@code me}: đang chờ (kèm lúc bắt đầu chờ), đang trong một buổi (kèm token mới), hoặc rảnh. */
    @Transactional(readOnly = true)
    public MatchStateResponse state(Long me) {
        MatchSession active = matches.findActiveOf(me).orElse(null);
        if (active != null) {
            return new MatchStateResponse("MATCHED", null, view(me, active));
        }
        MatchQueueEntry waiting = queue.findByUserId(me).orElse(null);
        if (waiting != null) {
            return new MatchStateResponse("WAITING", waiting.getEnqueuedAt(), null);
        }
        return new MatchStateResponse("IDLE", null, null);
    }

    /** Dựng buổi theo góc nhìn của {@code me}; buổi còn ACTIVE kèm token vào phòng MỚI ký cho {@code me}. */
    public MatchSessionResponse view(Long me, MatchSession s) {
        Long peerId = s.peerOf(me);
        User peer = users.findById(peerId).orElse(null);
        PeerResponse peerDto = peer == null ? new PeerResponse(peerId, "Người dùng", null)
                : new PeerResponse(peer.getId(), peer.getDisplayName(), peer.getAvatarUrl());
        CallSession room = callSessions.findByMatchSessionId(s.getId()).orElse(null);
        RtcCredentialsResponse agora = s.isActive() && room != null ? RtcCredentialsResponse.of(tokens.issue(room.getSdkChannel(), me)) : null;
        boolean iAmA = me.equals(s.getUserAId());
        Boolean peerMic = room == null ? null : iAmA ? room.getBMic() : room.getAMic();
        Boolean peerCamera = room == null ? null : iAmA ? room.getBCam() : room.getACam();
        Long conversationId = conversationService.findIdBetween(s.getUserAId(), s.getUserBId()).orElse(null);
        return new MatchSessionResponse(s.getId(), s.getStatus(), s.getTopic(), peerDto, conversationId, s.getStartedAt(), agora, peerMic, peerCamera);
    }

    // ------------------------------------------------------------------ mic / camera, đánh giá

    /**
     * BÁO MIC / CAMERA của mình trong phòng gọi (từng phần: trường nào null thì giữ nguyên; phải có ít nhất một). Chỉ khi buổi còn ACTIVE (409 SESSION_ENDED nếu đã kết thúc).
     * Người kia nhận PEER_MEDIA kèm trạng thái đầy đủ hiện tại của mình; ai mở lại app thì đọc peerMic / peerCamera ở GET /api/match/current.
     * Không phải người trong buổi thì 404 SESSION_NOT_FOUND. Hình và tiếng vẫn đi qua SDK; đây chỉ là biểu tượng "đối phương tắt mic" cho khớp sau khi rớt mạng.
     */
    @Transactional
    public void updateMedia(Long me, UUID sessionId, Boolean mic, Boolean camera) {
        if (mic == null && camera == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Gửi ít nhất một trong hai: mic hoặc camera");
        }
        MatchSession s = requireParticipant(me, sessionId);
        if (!s.isActive()) {
            throw new ApiException(HttpStatus.CONFLICT, "SESSION_ENDED", "Buổi luyện đã kết thúc");
        }
        boolean iAmA = me.equals(s.getUserAId());
        if (iAmA) {
            callSessions.updateMediaOfA(sessionId, mic, camera);
        } else {
            callSessions.updateMediaOfB(sessionId, mic, camera);
        }
        CallSession room = callSessions.findByMatchSessionId(sessionId).orElseThrow();
        events.publishEvent(new MatchEvents.PeerMedia(sessionId, me, s.peerOf(me), iAmA ? room.getAMic() : room.getBMic(), iAmA ? room.getACam() : room.getBCam()));
    }

    /**
     * ĐÁNH GIÁ 👍 (1) / 👎 (-1) về người kia SAU KHI buổi kết thúc. Buổi còn đang diễn ra thì 409 SESSION_NOT_ENDED. Đánh giá lại thì ghi đè đánh giá cũ của chính mình.
     * Không phải người trong buổi thì 404 SESSION_NOT_FOUND; rating khác 1 và -1 thì 400. Đánh giá chỉ để thống kê, không ảnh hưởng điểm hay trình độ của ai.
     */
    @Transactional
    public void rate(Long me, UUID sessionId, Integer rating) {
        if (rating == null || (rating != 1 && rating != -1)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "rating phải là 1 (👍) hoặc -1 (👎)");
        }
        MatchSession s = requireParticipant(me, sessionId);
        if (s.isActive()) {
            throw new ApiException(HttpStatus.CONFLICT, "SESSION_NOT_ENDED", "Chỉ đánh giá được sau khi buổi luyện kết thúc");
        }
        matches.rate(sessionId, me, rating);
    }

    // ------------------------------------------------------------------ kết thúc

    /**
     * {@code me} kết thúc buổi {@code sessionId} với lý do END hoặc NEXT. Không phải người trong buổi thì 404 SESSION_NOT_FOUND.
     * Buổi đã kết thúc rồi (người kia bấm trước, hoặc bấm lặp lại) thì trả lại kết quả cuối, không làm gì thêm.
     */
    @Transactional
    public SessionSummaryResponse end(Long me, UUID sessionId, String reason) {
        MatchSession s = requireParticipant(me, sessionId);
        activity.lockBoth(s.getUserAId(), s.getUserBId());
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        if (matches.end(sessionId, reason, now) == 1) {
            return finish(matches.findById(sessionId).orElseThrow(), me, now);
        }
        return summaryOf(matches.findById(sessionId).orElseThrow());
    }

    /**
     * Server tự kết thúc vì một người mất kết nối quá lâu ({@code since} = lúc họ mất kết nối, tính thời lượng tới đó). Trả true nếu buổi vừa được
     * kết thúc bởi lời gọi này, false nếu đã có người kết thúc trước.
     */
    @Transactional
    public boolean endDisconnected(UUID sessionId, Instant since) {
        MatchSession s = matches.findById(sessionId).orElse(null);
        if (s == null || !s.isActive()) {
            return false;
        }
        activity.lockBoth(s.getUserAId(), s.getUserBId());
        Instant at = since.truncatedTo(ChronoUnit.MICROS);
        if (at.isBefore(s.getStartedAt())) {
            at = s.getStartedAt();
        }
        if (matches.end(sessionId, DISCONNECT, at) == 1) {
            finish(matches.findById(sessionId).orElseThrow(), null, at);
            return true;
        }
        return false;
    }

    /** Một người chặn người kia: buổi đang diễn ra giữa hai người kết thúc ngay (cùng giao dịch với việc chặn). */
    @EventListener
    @Transactional
    public void onBlocked(UserBlockedEvent e) {
        matches.findActiveOf(e.blockerId())
                .filter(s -> s.isParticipant(e.blockedId()))
                .ifPresent(s -> end(e.blockerId(), s.getId(), END));
    }

    /** Buổi vừa chuyển sang ENDED: đóng phòng, mở cuộc trò chuyện, ghi phút luyện cho cả hai, phát sự kiện. */
    private SessionSummaryResponse finish(MatchSession s, Long endedBy, Instant endedAt) {
        int seconds = (int) Math.max(0, Duration.between(s.getStartedAt(), endedAt).getSeconds());
        callSessions.closeForMatch(s.getId(), endedAt, seconds);
        Long conversationId = conversationService.openBetween(s.getUserAId(), s.getUserBId());
        String ref = "match:" + s.getId();
        practice.record(new Practice(s.getUserAId(), Kind.HUMAN, null, s.getUserBId(), seconds, endedAt, ref));
        practice.record(new Practice(s.getUserBId(), Kind.HUMAN, null, s.getUserAId(), seconds, endedAt, ref));
        events.publishEvent(new MatchEvents.Ended(s.getId(), s.getEndReason(), endedBy, s.getUserAId(), s.getUserBId(), seconds, conversationId));
        return new SessionSummaryResponse(s.getId(), s.getEndReason(), seconds, conversationId);
    }

    private SessionSummaryResponse summaryOf(MatchSession s) {
        int seconds = s.getEndedAt() == null ? 0 : (int) Math.max(0, Duration.between(s.getStartedAt(), s.getEndedAt()).getSeconds());
        return new SessionSummaryResponse(s.getId(), s.getEndReason(), seconds, conversationService.openBetween(s.getUserAId(), s.getUserBId()));
    }

    private MatchSession requireParticipant(Long me, UUID sessionId) {
        return matches.findById(sessionId == null ? new UUID(0, 0) : sessionId)
                .filter(s -> s.isParticipant(me))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SESSION_NOT_FOUND", "Không tìm thấy buổi luyện"));
    }
}

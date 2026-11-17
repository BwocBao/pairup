package com.pairup.call.service;

import com.pairup.activity.UserActivity;
import com.pairup.call.dto.CallResponse;
import com.pairup.call.dto.RtcCredentialsResponse;
import com.pairup.call.entity.CallSession;
import com.pairup.call.entity.DirectCall;
import com.pairup.call.repository.CallSessionRepository;
import com.pairup.call.repository.DirectCallRepository;
import com.pairup.call.service.CallEvents.Accepted;
import com.pairup.call.service.CallEvents.Closed;
import com.pairup.call.service.CallEvents.Invited;
import com.pairup.chat.dto.PeerResponse;
import com.pairup.chat.entity.Conversation;
import com.pairup.chat.service.ConversationService;
import com.pairup.chat.service.UserBlockedEvent;
import com.pairup.common.error.ApiException;
import com.pairup.common.log.EventLog;
import com.pairup.notification.repository.NotificationRepository;
import com.pairup.progress.service.PracticeService;
import com.pairup.progress.service.PracticeService.Kind;
import com.pairup.progress.service.PracticeService.Practice;
import com.pairup.user.entity.User;
import com.pairup.user.repository.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * GỌI VIDEO CHO BẠN BÈ (mời luyện lại). Hai người đã là bạn, không chặn nhau, một người bấm gọi, người kia nhận hoặc không.
 *
 * VÒNG ĐỜI một cuộc gọi (cột status của direct_call):
 *   RINGING --nhận--> ACCEPTED --một bên kết thúc--> ENDED            (có ghi phút luyện cho CẢ HAI)
 *   RINGING --người nhận từ chối--> REJECTED
 *   RINGING --người gọi hủy--> CANCELLED       (người nhận có mục "cuộc gọi lỡ")
 *   RINGING --hết 60 giây--> EXPIRED           (người nhận có mục "cuộc gọi lỡ")
 *   (tạo thẳng) BUSY                           (người nhận đang ở cuộc gọi khác; người nhận có mục "cuộc gọi lỡ")
 *
 * QUY TẮC
 *  - Chỉ gọi được khi đã là bạn (403 NOT_FRIENDS) và không chặn nhau (403 BLOCKED).
 *  - "BẬN" (xem UserActivity.isBusy) = đang có cuộc ACCEPTED, hoặc cuộc RINGING chưa hết hạn, ở bất kỳ cuộc trò chuyện nào, ở vai người gọi hay
 *    người nhận; hoặc đang chờ ghép; hoặc đang trong một buổi ghép ngẫu nhiên. Người gọi đang bận thì không gọi thêm được (409 ALREADY_IN_CALL).
 *    Người nhận đang bận thì cuộc gọi được ghi là BUSY, người gọi biết ngay. Khi có gia sư AI thì thêm điều kiện "đang luyện AI" vào UserActivity.
 *  - Hai người bấm gọi nhau cùng lúc: cuộc thứ hai tự thành "nhận cuộc gọi kia".
 *  - Bấm gọi lặp lại khi cuộc của mình đang đổ chuông: trả lại cuộc đó, không tạo thêm.
 *  - Phút luyện tính từ lúc nhận (accepted_at) tới lúc kết thúc, ghi cho cả hai qua PracticeService (dưới 30 giây thì không tính).
 *  - Chặn nhau giữa chừng: cuộc đang đổ chuông bị hủy, cuộc đang gọi bị kết thúc (xem {@link #onBlocked}).
 *  - Server không biết máy nào sập (tiếng đi thẳng giữa hai máy qua SDK), nên cuộc đang gọi quá pairup.call.max-duration (2 giờ) thì tự kết thúc.
 *
 * ĐUA NHAU: nhận, từ chối, hủy, hết hạn có thể xảy ra gần như cùng lúc. Mỗi việc là MỘT câu UPDATE có điều kiện trên trạng thái hiện tại
 * (xem DirectCallRepository); đúng một câu thắng, chỉ người thắng mới ghi thông báo, đẩy sự kiện, ghi phút luyện. Người thua đọc lại trạng thái
 * và nhận lỗi 409 (hoặc kết quả nếu việc của họ đã xảy ra rồi: bấm lặp lại vô hại). Riêng việc TẠO cuộc gọi phải kiểm tra "bận" rồi mới chèn,
 * hai việc đó không gộp được thành một câu, nên giữ khóa người dùng của cả hai bên trong lúc làm (xem {@link #lockBoth}).
 */
@Service
public class CallService {

    private static final String RINGING = "RINGING";
    private static final String ACCEPTED = "ACCEPTED";
    private static final String ENDED = "ENDED";
    private static final String REJECTED = "REJECTED";
    private static final String CANCELLED = "CANCELLED";
    private static final String EXPIRED = "EXPIRED";
    private static final String MISSED_CALL = "MISSED_CALL";

    /** Kết quả bấm gọi. {@code created} = false khi trả lại cuộc đã có (bấm lặp lại) hoặc nhận cuộc gọi kia (gọi nhau cùng lúc). */
    public record Started(CallResponse call, boolean created) {
    }

    private final DirectCallRepository calls;
    private final CallSessionRepository sessions;
    private final ConversationService conversationService;
    private final NotificationRepository notifications;
    private final PracticeService practice;
    private final UserRepository users;
    private final RtcTokenProvider tokens;
    private final ApplicationEventPublisher events;
    private final UserActivity activity;

    @Value("${pairup.call.ring-seconds:60}") private int ringSeconds;
    @Value("${pairup.call.max-duration:PT2H}") private Duration maxDuration;

    public CallService(DirectCallRepository calls, CallSessionRepository sessions, ConversationService conversationService,
                       NotificationRepository notifications, PracticeService practice, UserRepository users,
                       RtcTokenProvider tokens, ApplicationEventPublisher events, UserActivity activity) {
        this.calls = calls;
        this.sessions = sessions;
        this.conversationService = conversationService;
        this.notifications = notifications;
        this.practice = practice;
        this.users = users;
        this.tokens = tokens;
        this.events = events;
        this.activity = activity;
    }

    // ------------------------------------------------------------------ bắt đầu

    /**
     * BẤM GỌI. Các bước:
     * 1. Phải thuộc cuộc trò chuyện (404), server đã cấu hình SDK gọi (503), đã là bạn (403 NOT_FRIENDS), không chặn nhau (403 BLOCKED).
     * 2. Giữ khóa người dùng của cả hai bên tới hết giao dịch; từ đây không ai khác tạo cuộc gọi liên quan tới hai người này.
     * 3. Cuộc đổ chuông của cặp này đã quá hạn mà chưa kịp quét thì đóng nó trước (không để nó chắn đường).
     * 4. Cặp này đang có cuộc hoạt động: của mình đang đổ chuông thì trả lại; của người kia đang đổ chuông thì NHẬN nó (gọi nhau cùng lúc);
     *    đang gọi thì 409 ALREADY_IN_CALL.
     * 5. Mình đang ở cuộc gọi khác thì 409 ALREADY_IN_CALL. Người kia đang ở cuộc gọi khác thì ghi cuộc BUSY (người kia có mục cuộc gọi lỡ).
     * 6. Còn lại: tạo cuộc đổ chuông 60 giây; sau commit người kia nhận INVITE qua WebSocket và FCM.
     */
    @Transactional
    public Started start(Long me, Long conversationId) {
        Conversation conv = conversationService.requireMember(me, conversationId);
        Long peer = conv.peerOf(me);
        if (!tokens.isConfigured()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "CALL_NOT_CONFIGURED", "Máy chủ chưa cấu hình dịch vụ gọi video");
        }
        if (conversationService.isBlocked(me, peer)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "BLOCKED", "Không thể gọi khi đang chặn nhau");
        }
        if (!"FRIENDS".equals(conv.getFriendStatus())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_FRIENDS", "Chỉ gọi được cho người đã là bạn");
        }
        lockBoth(me, peer);

        // PostgreSQL lưu giờ đến micro giây: cắt sẵn để giờ gửi trong sự kiện giống hệt giờ đọc lại từ CSDL
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        markExpired(calls.expireDueIn(conv.getId(), now));

        Optional<DirectCall> active = calls.findActiveIn(conv.getId());
        if (active.isPresent()) {
            DirectCall a = active.get();
            if (RINGING.equals(a.getStatus()) && me.equals(a.getCallerId())) {
                return new Started(view(me, a, now), false);
            }
            if (RINGING.equals(a.getStatus()) && me.equals(a.getCalleeId())) {
                return new Started(acceptRinging(me, a.getId(), now), false);
            }
            throw alreadyInCall();
        }
        if (activity.isBusy(me, now)) {
            throw alreadyInCall();
        }

        UUID id = UUID.randomUUID();
        if (activity.isBusy(peer, now)) {
            calls.insertBusy(id, conv.getId(), me, peer, now);
            addMissedCall(peer, me, conv.getId());
            EventLog.info("call.busy", "callId", id, "callerId", me, "calleeId", peer, "conversationId", conv.getId());   // người kia đang ở cuộc gọi khác
            return new Started(view(me, load(id), now), true);
        }
        Instant expiresAt = now.plusSeconds(ringSeconds);
        calls.insertRinging(id, conv.getId(), me, peer, now, expiresAt);
        events.publishEvent(new Invited(id, conv.getId(), me, peer, expiresAt));
        return new Started(view(me, load(id), now), true);
    }

    // ------------------------------------------------------------------ nhận, từ chối, kết thúc

    /**
     * NGƯỜI NHẬN BẤM NHẬN. Thắng được khi cuộc gọi còn RINGING và chưa hết hạn: chuyển ACCEPTED, tạo phòng, ký token cho cả hai
     * (người nhận lấy ngay trong kết quả, người gọi nhận qua sự kiện ACCEPTED). Nhận lặp lại khi đã ACCEPTED thì trả lại kết quả (kèm token mới).
     * Đã hết hạn thì 409 CALL_EXPIRED; đã bị hủy, từ chối hoặc kết thúc thì 409 CALL_NOT_RINGING. Người gọi bấm nhận thì 403 NOT_CALLEE.
     */
    @Transactional
    public CallResponse accept(Long me, UUID callId) {
        DirectCall c = requireParticipant(me, callId);
        requireCallee(me, c);
        return acceptRinging(me, callId, Instant.now());
    }

    /**
     * NGƯỜI NHẬN TỪ CHỐI (thắng khi còn RINGING và chưa hết hạn): REJECTED, người gọi nhận sự kiện REJECTED, không ghi cuộc gọi lỡ.
     * Từ chối lặp lại thì trả lại kết quả. Đã hết hạn thì 409 CALL_EXPIRED; đã nhận, hủy hoặc kết thúc thì 409 CALL_NOT_RINGING.
     */
    @Transactional
    public CallResponse reject(Long me, UUID callId) {
        DirectCall c = requireParticipant(me, callId);
        requireCallee(me, c);
        Instant now = Instant.now();
        if (calls.reject(callId, me, now) == 1) {
            DirectCall done = load(callId);
            notifications.resolveMissedCalls(done.getConversationId());      // hai người đã liên lạc (dù là từ chối): hết nút "Mời luyện lại"
            events.publishEvent(closed(REJECTED, done, null));
            return view(me, done, now);
        }
        DirectCall current = load(callId);
        if (REJECTED.equals(current.getStatus())) {
            return view(me, current, now);
        }
        throw notRinging(current, now);
    }

    /**
     * KẾT THÚC. Một API cho hai việc, theo trạng thái:
     *  - Người GỌI bấm khi chưa ai nhận: HỦY (CANCELLED), người nhận có mục cuộc gọi lỡ.
     *  - Một trong hai bấm khi đang gọi: ENDED, ghi phút luyện cho cả hai, người kia nhận sự kiện ENDED.
     *  - Cuộc đã đóng rồi (ENDED, CANCELLED, EXPIRED, REJECTED, BUSY): không làm gì, trả lại kết quả cuối (hai máy cùng bấm, hoặc bấm đúng lúc hết hạn).
     *  - Người NHẬN bấm khi còn đổ chuông: 409 NOT_CALLER (phải dùng từ chối).
     */
    @Transactional
    public CallResponse end(Long me, UUID callId) {
        requireParticipant(me, callId);
        Instant now = Instant.now();
        if (calls.cancel(callId, me, now) == 1) {
            DirectCall done = load(callId);
            addMissedCall(done.getCalleeId(), done.getCallerId(), done.getConversationId());
            events.publishEvent(closed(CANCELLED, done, null));
            return view(me, done, now);
        }
        if (calls.end(callId, me, now) == 1) {
            return view(me, finishEnded(load(callId), true), now);
        }
        DirectCall c = load(callId);
        if (RINGING.equals(c.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_CALLER", "Chỉ người gọi mới hủy được lời mời; người được gọi hãy dùng từ chối");
        }
        return view(me, c, now);
    }

    /**
     * BÁO MIC / CAMERA của mình trong cuộc gọi (từng phần: trường nào null thì giữ nguyên; phải có ít nhất một, nếu không 400). Cùng cách với buổi ghép cặp
     * (MatchSessionService.updateMedia). Chỉ khi cuộc gọi đang ACCEPTED: còn đổ chuông thì chưa có phòng, đã đóng thì vô nghĩa, cả hai trường hợp là 409 CALL_NOT_ACCEPTED.
     * Người kia nhận PEER_MEDIA kèm trạng thái đầy đủ hiện tại của mình; ai mở lại app thì đọc peerMic, peerCamera ở GET /api/calls/{callId}.
     * Không phải người trong cuộc gọi thì 404 CALL_NOT_FOUND. Hình và tiếng vẫn đi qua SDK; đây chỉ là biểu tượng "đối phương tắt mic" cho khớp sau khi rớt mạng.
     */
    @Transactional
    public void updateMedia(Long me, UUID callId, Boolean mic, Boolean camera) {
        if (mic == null && camera == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Gửi ít nhất một trong hai: mic hoặc camera");
        }
        DirectCall c = requireParticipant(me, callId);
        if (!ACCEPTED.equals(c.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "CALL_NOT_ACCEPTED", "Cuộc gọi chưa được nhận hoặc đã kết thúc");
        }
        boolean iAmCaller = me.equals(c.getCallerId());
        if (iAmCaller) {
            sessions.updateMediaOfCaller(callId, mic, camera);
        } else {
            sessions.updateMediaOfCallee(callId, mic, camera);
        }
        CallSession room = sessions.findByDirectCallId(callId).orElseThrow();
        events.publishEvent(new CallEvents.PeerMedia(callId, c.getConversationId(), me, c.peerOf(me),
                iAmCaller ? room.getAMic() : room.getBMic(), iAmCaller ? room.getACam() : room.getBCam()));
    }

    /**
     * HỎI LẠI TRẠNG THÁI (app mở lên từ thông báo đẩy, hoặc vừa nối lại mạng, cần biết cuộc gọi còn đổ chuông không). Khi cuộc gọi đang ACCEPTED,
     * kết quả có thông tin vào phòng với token MỚI: đây cũng là cách xin token khi token cũ sắp hết hạn.
     */
    @Transactional(readOnly = true)
    public CallResponse get(Long me, UUID callId) {
        return view(me, requireParticipant(me, callId), Instant.now());
    }

    // ------------------------------------------------------------------ việc nền

    /** Đóng các cuộc đổ chuông đã quá hạn (EXPIRED, ghi cuộc gọi lỡ). Trả số cuộc đã đóng. Gọi định kỳ bởi CallSweeper. */
    @Transactional
    public int expireDue() {
        List<UUID> ids = calls.expireDue(Instant.now());
        markExpired(ids);
        return ids.size();
    }

    /** Kết thúc các cuộc đang gọi quá pairup.call.max-duration (lưới an toàn khi một máy sập). Trả số cuộc đã kết thúc. */
    @Transactional
    public int endStale() {
        Instant now = Instant.now();
        List<UUID> ids = calls.endStale(now.minus(maxDuration), now);
        ids.forEach(id -> finishEnded(load(id), false));
        return ids.size();
    }

    /**
     * Một người vừa CHẶN người kia: cuộc đang đổ chuông giữa hai người bị hủy (CANCELLED, không ghi cuộc gọi lỡ vì người kia đã bị chặn),
     * cuộc đang gọi bị kết thúc (ENDED, vẫn ghi phút đã nói). Chạy cùng giao dịch với việc chặn.
     */
    @EventListener
    @Transactional
    public void onBlocked(UserBlockedEvent e) {
        lockBoth(e.blockerId(), e.blockedId());
        Instant now = Instant.now();
        for (UUID id : calls.cancelRingingIn(e.conversationId(), now)) {
            events.publishEvent(closed(CANCELLED, load(id), null));
        }
        for (UUID id : calls.endAcceptedIn(e.conversationId(), now)) {
            finishEnded(load(id), true);
        }
    }

    /**
     * Admin vừa KHÓA tài khoản {@code userId}: mọi cuộc gọi với bạn bè của người này đang đổ chuông bị hủy, đang gọi bị kết thúc (cùng cách với khi bị chặn,
     * {@link #onBlocked}: không ghi cuộc gọi lỡ, vẫn ghi phút đã nói). Người kia nhận sự kiện kết thúc như thường. Chạy cùng giao dịch với việc khóa.
     */
    @Transactional
    public void onUserBanned(Long userId) {
        for (DirectCall call : calls.findActiveOf(userId)) {
            onBlocked(new UserBlockedEvent(userId, call.peerOf(userId), call.getConversationId()));
        }
    }

    // ------------------------------------------------------------------ nội bộ

    /** Nhận cuộc {@code callId} (đang đổ chuông, mình là người nhận). Dùng chung cho API nhận và cho trường hợp hai người gọi nhau cùng lúc. */
    private CallResponse acceptRinging(Long me, UUID callId, Instant now) {
        if (calls.accept(callId, me, now) == 1) {
            DirectCall c = load(callId);
            notifications.resolveMissedCalls(c.getConversationId());         // nghe máy rồi: hết nút "Mời luyện lại"
            UUID sessionId = UUID.randomUUID();
            String channel = "pu" + sessionId.toString().replace("-", "");
            sessions.open(sessionId, callId, channel, now);
            events.publishEvent(new Accepted(callId, c.getConversationId(), c.getCallerId(), c.getCalleeId(), tokens.issue(channel, c.getCallerId())));
            return view(me, load(callId), now);
        }
        DirectCall c = load(callId);
        if (ACCEPTED.equals(c.getStatus())) {
            return view(me, c, now);
        }
        throw notRinging(c, now);
    }

    /**
     * Cuộc gọi vừa chuyển sang ENDED: đóng phòng, ghi phút luyện cho CẢ HAI, đẩy sự kiện ENDED. Trả lại cuộc gọi.
     * {@code counts} = false cho cuộc bị SERVER kết thúc vì quá lâu (endStale): không ai bấm kết thúc nên không biết họ thật sự nói chuyện bao lâu,
     * không ghi phút luyện (thà thiếu còn hơn cộng 2 giờ cho một cuộc mà hai máy đã sập), thời lượng ghi 0.
     */
    private DirectCall finishEnded(DirectCall c, boolean counts) {
        Integer measured = durationOf(c);
        int seconds = counts && measured != null ? measured : 0;
        sessions.close(c.getId(), c.getEndedAt(), seconds);
        if (counts) {
            String ref = "call:" + c.getId();
            practice.record(new Practice(c.getCallerId(), Kind.HUMAN, null, c.getCalleeId(), seconds, c.getEndedAt(), ref));
            practice.record(new Practice(c.getCalleeId(), Kind.HUMAN, null, c.getCallerId(), seconds, c.getEndedAt(), ref));
        }
        events.publishEvent(closed(ENDED, c, counts ? seconds : null));
        return c;
    }

    /** Các cuộc vừa chuyển sang EXPIRED: người nhận có mục cuộc gọi lỡ, cả hai nhận sự kiện EXPIRED. */
    private void markExpired(List<UUID> ids) {
        for (UUID id : ids) {
            DirectCall c = load(id);
            addMissedCall(c.getCalleeId(), c.getCallerId(), c.getConversationId());
            events.publishEvent(closed(EXPIRED, c, null));
        }
    }

    /**
     * Ghi mục "cuộc gọi lỡ" cho người được gọi. Đóng các cuộc gọi lỡ cũ của cuộc trò chuyện này trước (đặt resolved_at), nên người dùng chỉ thấy
     * MỘT nút "Mời luyện lại" cho mỗi người, ở cuộc gọi lỡ mới nhất, chứ không phải cả dãy nút cho từng lần gọi lỡ.
     */
    private void addMissedCall(Long calleeId, Long callerId, Long conversationId) {
        notifications.resolveMissedCalls(conversationId);
        notifications.add(calleeId, MISSED_CALL, callerId, conversationId);
    }

    /** Giữ khóa người dùng của cả hai bên theo thứ tự id tăng dần (xem UserActivity.lockBoth). */
    private void lockBoth(Long a, Long b) {
        activity.lockBoth(a, b);
    }

    private DirectCall load(UUID id) {
        return calls.findById(id).orElseThrow();
    }

    private DirectCall requireParticipant(Long me, UUID callId) {
        return calls.findById(callId == null ? new UUID(0, 0) : callId)
                .filter(c -> c.isParticipant(me))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CALL_NOT_FOUND", "Không tìm thấy cuộc gọi"));
    }

    private static void requireCallee(Long me, DirectCall c) {
        if (!me.equals(c.getCalleeId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_CALLEE", "Chỉ người được gọi mới nhận hoặc từ chối được");
        }
    }

    private static ApiException alreadyInCall() {
        return new ApiException(HttpStatus.CONFLICT, "ALREADY_IN_CALL", "Bạn đang bận (đang tìm bạn luyện, đang nói với người khác, đang luyện với AI hoặc đang trong một cuộc gọi khác)");
    }

    private static ApiException notRinging(DirectCall c, Instant now) {
        if (EXPIRED.equals(effectiveStatus(c, now))) {
            return new ApiException(HttpStatus.CONFLICT, "CALL_EXPIRED", "Cuộc gọi đã hết hạn");
        }
        return new ApiException(HttpStatus.CONFLICT, "CALL_NOT_RINGING", "Cuộc gọi không còn đổ chuông (" + c.getStatus() + ")");
    }

    private static Closed closed(String type, DirectCall c, Integer durationSeconds) {
        return new Closed(type, c.getId(), c.getConversationId(), c.getCallerId(), c.getCalleeId(), durationSeconds);
    }

    /** Trạng thái hiệu lực: cuộc đang đổ chuông đã quá hạn (chưa kịp quét) được coi là EXPIRED. */
    private static String effectiveStatus(DirectCall c, Instant now) {
        return RINGING.equals(c.getStatus()) && !c.getExpiresAt().isAfter(now) ? EXPIRED : c.getStatus();
    }

    /** Số giây đã nói chuyện (từ lúc nhận tới lúc kết thúc); null nếu chưa được nhận hoặc chưa kết thúc. */
    private static Integer durationOf(DirectCall c) {
        if (c.getAcceptedAt() == null || c.getEndedAt() == null) {
            return null;
        }
        return (int) Math.max(0, Duration.between(c.getAcceptedAt(), c.getEndedAt()).getSeconds());
    }

    /** Dựng kết quả trả về theo góc nhìn của {@code me}; cuộc đang ACCEPTED kèm token vào phòng MỚI ký cho {@code me}. */
    private CallResponse view(Long me, DirectCall c, Instant now) {
        Long peerId = c.peerOf(me);
        User peer = users.findById(peerId).orElse(null);
        PeerResponse peerDto = peer == null ? new PeerResponse(peerId, "Người dùng", null)
                : new PeerResponse(peer.getId(), peer.getDisplayName(), peer.getAvatarUrl());
        RtcCredentialsResponse agora = null;
        CallSession room = sessions.findByDirectCallId(c.getId()).orElse(null);
        if (ACCEPTED.equals(c.getStatus()) && room != null) {
            agora = RtcCredentialsResponse.of(tokens.issue(room.getSdkChannel(), me));
        }
        boolean iAmCaller = me.equals(c.getCallerId());
        // mic, camera của NGƯỜI KIA: người gọi là "a", người được gọi là "b" trong call_session; null = chưa báo (hoặc chưa có phòng)
        Boolean peerMic = room == null ? null : iAmCaller ? room.getBMic() : room.getAMic();
        Boolean peerCamera = room == null ? null : iAmCaller ? room.getBCam() : room.getACam();
        return new CallResponse(c.getId(), c.getConversationId(), effectiveStatus(c, now), iAmCaller ? "CALLER" : "CALLEE",
                peerDto, c.getCreatedAt(), c.getExpiresAt(), c.getAcceptedAt(), c.getEndedAt(), durationOf(c), agora, peerMic, peerCamera);
    }
}

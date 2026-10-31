package com.pairup.chat.service;

import com.pairup.chat.dto.ConversationResponse;
import com.pairup.chat.dto.MessageResponse;
import com.pairup.chat.dto.PeerResponse;
import com.pairup.chat.entity.BlockedUser;
import com.pairup.chat.entity.Conversation;
import com.pairup.chat.entity.DirectMessage;
import com.pairup.chat.repository.BlockedUserRepository;
import com.pairup.chat.repository.ConversationRepository;
import com.pairup.chat.repository.DirectMessageRepository;
import com.pairup.common.error.ApiException;
import com.pairup.common.ratelimit.RateLimiter;
import com.pairup.user.entity.User;
import com.pairup.user.repository.UserRepository;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cuộc trò chuyện giữa hai người: tạo, kiểm tra quyền truy cập, danh sách (màn Tin nhắn), chặn và bỏ chặn.
 * Việc gửi và đọc tin nằm ở MessageService.
 *
 * NGUYÊN TẮC QUYỀN TRUY CẬP (chống đọc trộm): mọi API có {conversationId} đều gọi requireMember trước tiên. Mã cuộc trò chuyện tăng
 * dần nên đoán được; nếu thiếu bước này, ai cũng đọc được tin của người khác bằng cách thử mã. Không phải thành viên thì báo
 * NOT_FOUND (không báo "cấm") để không lộ cuộc trò chuyện đó có tồn tại.
 */
@Service
public class ConversationService {

    /** Kết quả mở cuộc trò chuyện: created = true nếu vừa tạo mới, false nếu đã có từ trước. */
    public record Opened(Conversation conversation, boolean created) {
    }

    /** Tối đa bấy nhiêu cuộc trò chuyện trong danh sách (chưa phân trang). */
    private static final int LIST_LIMIT = 100;

    private final ConversationRepository conversations;
    private final DirectMessageRepository messages;
    private final BlockedUserRepository blocked;
    private final UserRepository users;
    private final RateLimiter rateLimiter;
    private final ApplicationEventPublisher events;

    @Value("${pairup.chat.dev-create-enabled:false}") private boolean devCreateEnabled;
    @Value("${pairup.rate-limit.conversation-create-per-hour:30}") private int createPerHour;

    public ConversationService(ConversationRepository conversations, DirectMessageRepository messages,
                               BlockedUserRepository blocked, UserRepository users, RateLimiter rateLimiter,
                               ApplicationEventPublisher events) {
        this.conversations = conversations;
        this.messages = messages;
        this.blocked = blocked;
        this.users = users;
        this.rateLimiter = rateLimiter;
        this.events = events;
    }

    // ------------------------------------------------------------------ tạo / mở

    /**
     * MỞ cuộc trò chuyện với một người (đã có thì trả lại cái cũ). ĐÂY LÀ ĐƯỜNG TẠM cho giai đoạn phát triển.
     *
     * Theo thiết kế thật, cuộc trò chuyện chỉ sinh ra SAU KHI hai người được ghép cặp luyện chung (chức năng ghép cặp, chưa làm).
     * Trong lúc chưa có ghép cặp, đường này cho phép nhắn thử. Nó tắt mặc định (pairup.chat.dev-create-enabled = false) vì
     * để mở thì ai cũng nhắn được cho bất kỳ ai biết mã người dùng (mã tăng dần nên đoán được) => nguy cơ nhắn tin rác.
     * Phải tắt khi chạy thật; khi làm xong ghép cặp thì bỏ hẳn đường này.
     *
     * Các bước: (0) kiểm tra đang bật; (1) không tự nhắn cho mình; (2) giới hạn số lần tạo mỗi giờ; (3) người kia phải tồn tại,
     * đã xác nhận email, không bị khóa (không phân biệt các lý do để không lộ thông tin); (4) tạo kiểu "thêm nếu chưa có" rồi đọc lại,
     * nên hai người cùng mở một lúc vẫn chỉ ra một cuộc trò chuyện.
     */
    @Transactional
    public Opened open(Long me, Long otherId) {
        if (!devCreateEnabled) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FEATURE_DISABLED",
                    "Chức năng mở cuộc trò chuyện trực tiếp chưa được bật trên máy chủ");
        }
        if (otherId == null || otherId <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Mã người dùng không hợp lệ");
        }
        if (me.equals(otherId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Không thể nhắn tin cho chính mình");
        }
        rateLimiter.check("rl:conv-create:user:" + me, createPerHour, Duration.ofHours(1));

        users.findById(otherId)
                .filter(u -> u.isEmailVerified() && !"BANNED".equals(u.getStatus()))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy người dùng"));

        String key = Conversation.pairKey(me, otherId);
        int inserted = conversations.insertIfAbsent(Math.min(me, otherId), Math.max(me, otherId), key);
        Conversation c = conversations.findByPairKey(key).orElseThrow();
        return new Opened(c, inserted == 1);
    }

    /**
     * Mở (hoặc lấy lại) cuộc trò chuyện giữa hai người vừa được GHÉP CẶP, DÀNH CHO HỆ THỐNG, không qua công tắc dev và không cần người dùng gọi.
     * Gọi NGAY LÚC GHÉP để hai người nhắn được trong lúc gọi, cùng một khung chat với chat riêng. Đây là đường thật để cuộc trò chuyện với người lạ
     * sinh ra. Mới tạo thì đánh dấu from_match (ẩn khỏi danh sách cho tới khi có tin, xem ConversationRepository.findOfUser); đã có thì giữ nguyên.
     * Trả mã cuộc trò chuyện.
     */
    @Transactional
    public Long openBetween(Long a, Long b) {
        String key = Conversation.pairKey(a, b);
        conversations.insertForMatchIfAbsent(Math.min(a, b), Math.max(a, b), key);
        return conversations.findByPairKey(key).orElseThrow().getId();
    }

    /** Mã cuộc trò chuyện của hai người nếu đã có, không tạo mới (dùng khi chỉ đọc). */
    public Optional<Long> findIdBetween(Long a, Long b) {
        return conversations.findByPairKey(Conversation.pairKey(a, b)).map(Conversation::getId);
    }

    // ------------------------------------------------------------------ quyền truy cập

    /** Lấy cuộc trò chuyện nếu {@code me} thuộc về nó; không thì báo NOT_FOUND (xem ghi chú đầu lớp). */
    public Conversation requireMember(Long me, Long conversationId) {
        return conversations.findById(conversationId == null ? -1L : conversationId)
                .filter(c -> c.hasMember(me))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy cuộc trò chuyện"));
    }

    /** Có người nào trong hai người đang chặn người kia không (hai chiều). */
    public boolean isBlocked(Long a, Long b) {
        return blocked.existsBetween(a, b);
    }

    // ------------------------------------------------------------------ danh sách

    /** Danh sách cuộc trò chuyện của {@code me} cho màn Tin nhắn: hoạt động mới nhất lên đầu, tối đa 100. */
    @Transactional(readOnly = true)
    public List<ConversationResponse> list(Long me) {
        return build(me, conversations.findOfUser(me, PageRequest.of(0, LIST_LIMIT)));
    }

    /** Tóm tắt một cuộc trò chuyện (dùng khi mở/tạo, cùng dạng với một dòng của danh sách). */
    @Transactional(readOnly = true)
    public ConversationResponse summary(Long me, Conversation c) {
        return build(me, List.of(c)).get(0);
    }

    /**
     * Dựng danh sách trả về bằng NĂM câu truy vấn cố định (cuộc trò chuyện, người kia, tin cuối, số chưa đọc, chặn),
     * KHÔNG phải vài câu cho MỖI dòng: danh sách 100 dòng vẫn chỉ tốn 5 truy vấn.
     */
    private List<ConversationResponse> build(Long me, List<Conversation> convs) {
        if (convs.isEmpty()) {
            return List.of();
        }
        List<Long> ids = convs.stream().map(Conversation::getId).toList();
        List<Long> peerIds = convs.stream().map(c -> c.peerOf(me)).toList();

        Map<Long, User> peers = users.findAllById(peerIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        Map<Long, DirectMessage> lastMessages = messages.findLastOf(ids).stream()
                .collect(Collectors.toMap(DirectMessage::getConversationId, Function.identity()));
        Map<Long, Long> unread = messages.countUnread(ids, me).stream()
                .collect(Collectors.toMap(DirectMessageRepository.UnreadCount::getConversationId,
                        DirectMessageRepository.UnreadCount::getCnt));
        Set<Long> blockedByMe = new HashSet<>();
        Set<Long> blockedMe = new HashSet<>();
        for (BlockedUser b : blocked.findBetween(me, peerIds)) {
            if (b.getBlockerId().equals(me)) {
                blockedByMe.add(b.getBlockedId());
            } else {
                blockedMe.add(b.getBlockerId());
            }
        }

        return convs.stream().map(c -> {
            Long peerId = c.peerOf(me);
            User peer = peers.get(peerId);
            PeerResponse peerDto = peer == null
                    ? new PeerResponse(peerId, "Người dùng", null)
                    : new PeerResponse(peer.getId(), peer.getDisplayName(), peer.getAvatarUrl());
            DirectMessage last = lastMessages.get(c.getId());
            String blockStatus = blockedByMe.contains(peerId) ? "BLOCKED_BY_ME" : blockedMe.contains(peerId) ? "BLOCKED_ME" : "NONE";
            return new ConversationResponse(c.getId(), peerDto, last == null ? null : MessageResponse.from(last),
                    unread.getOrDefault(c.getId(), 0L), friendStatusFor(c, me), blockStatus,
                    c.getLastMessageAt(), c.getCreatedAt());
        }).toList();
    }

    /** Đổi trạng thái lưu trong CSDL (NONE/REQUESTED/FRIENDS) sang góc nhìn của {@code me}. */
    private static String friendStatusFor(Conversation c, Long me) {
        return switch (c.getFriendStatus()) {
            case "FRIENDS" -> "FRIENDS";
            case "REQUESTED" -> me.equals(c.getRequestedBy()) ? "REQUEST_SENT" : "REQUEST_RECEIVED";
            default -> "NONE";
        };
    }

    // ------------------------------------------------------------------ chặn

    /**
     * CHẶN người kia trong cuộc trò chuyện này. Từ đó cả hai chiều không nhắn được cho nhau. Không xóa tin cũ, không đổi quan hệ bạn bè.
     * Chặn lặp lại vô hại. Người bị chặn không được báo; họ chỉ thấy lỗi BLOCKED khi gửi và trạng thái BLOCKED_ME trong danh sách.
     * Cuộc gọi đang đổ chuông hoặc đang diễn ra giữa hai người bị kết thúc cùng giao dịch (xem CallService.onBlocked).
     */
    @Transactional
    public void block(Long me, Long conversationId) {
        Conversation c = requireMember(me, conversationId);
        Long peer = c.peerOf(me);
        blocked.insertIfAbsent(me, peer);
        events.publishEvent(new UserBlockedEvent(me, peer, c.getId()));
    }

    /** BỎ CHẶN (chỉ bỏ phần MÌNH chặn; nếu người kia cũng đang chặn mình thì vẫn không nhắn được). Gọi khi chưa chặn cũng không lỗi. */
    @Transactional
    public void unblock(Long me, Long conversationId) {
        Conversation c = requireMember(me, conversationId);
        blocked.delete(me, c.peerOf(me));
    }
}

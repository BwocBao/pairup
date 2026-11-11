package com.pairup.friend.service;

import com.pairup.chat.entity.Conversation;
import com.pairup.chat.repository.ConversationRepository;
import com.pairup.chat.service.ConversationService;
import com.pairup.common.error.ApiException;
import com.pairup.notification.repository.NotificationRepository;
import java.time.Instant;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * KẾT BẠN trong một cuộc trò chuyện (mỗi cặp hai người có đúng một). Không có tìm kiếm người dùng: chỉ kết bạn được với người đã có
 * cuộc trò chuyện chung (cuộc trò chuyện sinh ra từ một buổi ghép cặp ngẫu nhiên, xem module match).
 *
 * TRẠNG THÁI lưu ở cuộc trò chuyện: NONE (chưa là bạn) -> REQUESTED (có một lời mời đang chờ, người gửi ở requestedBy) -> FRIENDS (đã là bạn).
 *   - Gửi lời mời khi NONE: thành REQUESTED, người kia được báo. Bên nhận LUÔN được hỏi lại, không tự thành bạn.
 *   - Gửi lời mời khi người kia đã mời mình trước: thành FRIENDS ngay (hai người cùng muốn).
 *   - Bấm gửi lặp lại: không làm gì thêm (chỉ có một lời mời đang chờ cho mỗi cặp).
 *   - Chấp nhận: FRIENDS. Từ chối: về NONE, người mời được báo; có thể gửi lại ngay, không giới hạn số lần, không có thời gian chờ.
 *   - Hủy bạn: về NONE, cuộc trò chuyện và tin nhắn vẫn còn.
 *   - Đang chặn nhau (một chiều nào cũng tính) thì không gửi lời mời được. Chặn không đổi trạng thái bạn bè: bỏ chặn thì trở về như trước.
 *
 * ĐUA NHAU: hai người có thể bấm gần như cùng lúc, nên mọi thao tác đều nạp dòng cuộc trò chuyện KÈM KHÓA GHI (SELECT ... FOR UPDATE) rồi mới
 * quyết định theo trạng thái hiện tại. Người đến sau chờ người đến trước xong và thấy trạng thái mới (ví dụ A gửi, B gửi ngay sau đó: B thấy
 * lời mời của A nên hai người thành bạn). Không bao giờ có hai lời mời đang chờ, không thành bạn hai lần.
 *
 * GHI THÔNG BÁO (bảng notification) và đẩy sự kiện WebSocket (/user/queue/friend, xem FriendEventPublisher) xảy ra cùng giao dịch / sau khi giao dịch
 * commit, nên không bao giờ báo một việc mà database không có.
 */
@Service
public class FriendService {

    static final String FRIEND_REQUEST = "FRIEND_REQUEST";
    static final String FRIEND_ACCEPTED = "FRIEND_ACCEPTED";
    static final String FRIEND_DECLINED = "FRIEND_DECLINED";

    private static final String NONE = "NONE";
    private static final String REQUESTED = "REQUESTED";
    private static final String FRIENDS = "FRIENDS";

    private final ConversationRepository conversations;
    private final ConversationService conversationService;
    private final NotificationRepository notifications;
    private final ApplicationEventPublisher events;

    public FriendService(ConversationRepository conversations, ConversationService conversationService,
                         NotificationRepository notifications, ApplicationEventPublisher events) {
        this.conversations = conversations;
        this.conversationService = conversationService;
        this.notifications = notifications;
        this.events = events;
    }

    /**
     * GỬI LỜI MỜI KẾT BẠN (nút "Kết bạn" / "Lưu bạn luyện"). Các bước: khóa cuộc trò chuyện, không được chặn nhau (403 BLOCKED), rồi theo trạng thái:
     * NONE thì tạo lời mời (ghi thông báo cho người kia, đẩy FRIEND_REQUEST); REQUESTED do người kia gửi thì thành bạn ngay; REQUESTED do chính mình
     * hoặc đã FRIENDS thì không làm gì (bấm lặp lại vô hại).
     */
    @Transactional
    public Conversation sendRequest(Long me, Long conversationId) {
        Conversation c = lockMember(me, conversationId);
        Long peer = c.peerOf(me);
        if (conversationService.isBlocked(me, peer)) {
            throw blocked();
        }
        switch (c.getFriendStatus()) {
            case FRIENDS -> { }
            case REQUESTED -> {
                if (!me.equals(c.getRequestedBy())) {
                    becomeFriends(c, me);                   // người kia đã mời mình trước: hai bên cùng muốn
                }
            }
            default -> {
                c.setFriendStatus(REQUESTED);
                c.setRequestedBy(me);
                notifications.add(peer, FRIEND_REQUEST, me, c.getId());
                events.publishEvent(new FriendRequested(c.getId(), me, peer));
            }
        }
        return c;
    }

    /**
     * CHẤP NHẬN lời mời của người kia: thành bạn. Chưa có lời mời nào (hoặc lời mời là của chính mình) thì 409 NO_PENDING_REQUEST; đã là bạn rồi thì
     * không làm gì (hai thiết bị cùng bấm Chấp nhận, hoặc hai bên vừa cùng gửi). Đang chặn nhau thì không thành bạn được (403 BLOCKED).
     */
    @Transactional
    public Conversation accept(Long me, Long conversationId) {
        Conversation c = lockMember(me, conversationId);
        if (FRIENDS.equals(c.getFriendStatus())) {
            return c;
        }
        requirePendingFromPeer(c, me);
        if (conversationService.isBlocked(me, c.peerOf(me))) {
            throw blocked();
        }
        becomeFriends(c, me);
        return c;
    }

    /**
     * TỪ CHỐI lời mời của người kia: về NONE, người mời nhận FRIEND_DECLINED, mục lời mời của mình được đóng. Không có lời mời của người kia thì
     * 409 NO_PENDING_REQUEST. Vẫn từ chối được khi đang chặn nhau.
     */
    @Transactional
    public Conversation decline(Long me, Long conversationId) {
        Conversation c = lockMember(me, conversationId);
        requirePendingFromPeer(c, me);
        Long requester = c.getRequestedBy();
        c.setFriendStatus(NONE);
        c.setRequestedBy(null);
        notifications.resolveFriendRequests(c.getId());
        notifications.add(requester, FRIEND_DECLINED, me, c.getId());
        events.publishEvent(new FriendDeclined(c.getId(), me, requester));
        return c;
    }

    /**
     * HỦY BẠN: về NONE. Cuộc trò chuyện và tin nhắn vẫn còn, chỉ không gọi được cho tới khi kết bạn lại. Không phải bạn thì không làm gì (gọi lặp lại
     * vô hại) và không đụng tới lời mời đang chờ. Người kia không nhận sự kiện riêng; trạng thái mới thấy ở lần tải danh sách cuộc trò chuyện kế tiếp.
     */
    @Transactional
    public Conversation unfriend(Long me, Long conversationId) {
        Conversation c = lockMember(me, conversationId);
        if (FRIENDS.equals(c.getFriendStatus())) {
            c.setFriendStatus(NONE);
            c.setRequestedBy(null);
            c.setFriendsSince(null);
            events.publishEvent(new FriendRemoved(c.getId(), me, c.peerOf(me)));   // chỉ để ghi log (FriendEventLogger); app không nhận sự kiện này
        }
        return c;
    }

    // ------------------------------------------------------------------ nội bộ

    /**
     * Hai người thành bạn: đặt FRIENDS, đóng các lời mời còn chờ, ghi thông báo "Hai bạn đã là bạn" cho CẢ HAI, và đẩy FRIEND_ACCEPTED cho cả hai
     * (máy khác của người vừa bấm cũng nhận để cập nhật).
     */
    private void becomeFriends(Conversation c, Long byUserId) {
        c.setFriendStatus(FRIENDS);
        c.setRequestedBy(null);
        c.setFriendsSince(Instant.now());
        notifications.resolveFriendRequests(c.getId());
        notifications.add(c.getUserAId(), FRIEND_ACCEPTED, c.getUserBId(), c.getId());
        notifications.add(c.getUserBId(), FRIEND_ACCEPTED, c.getUserAId(), c.getId());
        events.publishEvent(new FriendsMade(c.getId(), c.getUserAId(), c.getUserBId(), byUserId));
    }

    /** Phải có lời mời đang chờ do NGƯỜI KIA gửi (không phải do chính mình). */
    private static void requirePendingFromPeer(Conversation c, Long me) {
        if (!REQUESTED.equals(c.getFriendStatus()) || me.equals(c.getRequestedBy())) {
            throw new ApiException(HttpStatus.CONFLICT, "NO_PENDING_REQUEST", "Không có lời mời kết bạn nào đang chờ bạn trả lời");
        }
    }

    /**
     * Nạp cuộc trò chuyện kèm khóa ghi, sau khi chắc {@code me} thuộc về nó (không thì NOT_FOUND, giống mọi API chat, không lộ cuộc trò chuyện của
     * người khác có tồn tại hay không). Kiểm tra thành viên TRƯỚC khi khóa để người ngoài không giữ khóa của cuộc trò chuyện không phải của họ.
     */
    private Conversation lockMember(Long me, Long conversationId) {
        Long id = conversationId == null ? -1L : conversationId;
        if (!conversations.isMember(id, me)) {
            throw notFound();
        }
        return conversations.findByIdForUpdate(id).orElseThrow(FriendService::notFound);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy cuộc trò chuyện");
    }

    private static ApiException blocked() {
        return new ApiException(HttpStatus.FORBIDDEN, "BLOCKED", "Không thể kết bạn khi đang chặn nhau");
    }

    // ------------------------------------------------------------------ sự kiện (đẩy xuống app SAU KHI commit, xem FriendEventPublisher)

    /** {@code requesterId} vừa gửi lời mời cho {@code recipientId}. */
    public record FriendRequested(Long conversationId, Long requesterId, Long recipientId) {
    }

    /** Hai người vừa thành bạn (userAId nhỏ hơn userBId); {@code byUserId} là người vừa bấm (người kia là người đã mời từ trước). */
    public record FriendsMade(Long conversationId, Long userAId, Long userBId, Long byUserId) {
    }

    /** {@code declinerId} vừa từ chối lời mời của {@code requesterId}. */
    public record FriendDeclined(Long conversationId, Long declinerId, Long requesterId) {
    }

    /** {@code byUserId} vừa hủy bạn với {@code otherUserId}. Chỉ FriendEventLogger nghe (ghi log); không đẩy xuống app. */
    public record FriendRemoved(Long conversationId, Long byUserId, Long otherUserId) {
    }
}

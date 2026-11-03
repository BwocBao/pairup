package com.pairup.friend.service;

import com.pairup.friend.dto.FriendEvent;
import com.pairup.friend.dto.FriendUserResponse;
import com.pairup.friend.service.FriendService.FriendDeclined;
import com.pairup.friend.service.FriendService.FriendRequested;
import com.pairup.friend.service.FriendService.FriendsMade;
import com.pairup.user.entity.User;
import com.pairup.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Đẩy sự kiện kết bạn xuống app qua WebSocket (kênh riêng /user/queue/friend). Chỉ chạy SAU KHI giao dịch đã commit (cùng cách với tin nhắn,
 * xem DmEventPublisher): giao dịch bị hủy thì không có gì được đẩy. Người nhận đang offline thì không nhận được; lời mời vẫn nằm trong bảng
 * notification và trạng thái nằm trong cuộc trò chuyện (app lấy lại bằng GET /api/conversations). Người offline còn được báo bằng FCM
 * (xem NotificationPushPublisher: nghe cùng các sự kiện FriendRequested, FriendsMade).
 * Lỗi đẩy chỉ ghi log, không làm hỏng việc kết bạn (đã lưu).
 */
@Component
public class FriendEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(FriendEventPublisher.class);
    private static final String QUEUE = "/queue/friend";

    private final SimpMessagingTemplate messaging;
    private final UserRepository users;

    public FriendEventPublisher(SimpMessagingTemplate messaging, UserRepository users) {
        this.messaging = messaging;
        this.users = users;
    }

    /** Người nhận lời mời nhận FRIEND_REQUEST, kèm thông tin người gửi. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onRequested(FriendRequested e) {
        push(e.recipientId(), "FRIEND_REQUEST", e.conversationId(), e.requesterId());
    }

    /** CẢ HAI người nhận FRIEND_ACCEPTED, mỗi người kèm thông tin người kia (máy khác của người vừa bấm cũng nhận để cập nhật). */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onFriendsMade(FriendsMade e) {
        push(e.userAId(), "FRIEND_ACCEPTED", e.conversationId(), e.userBId());
        push(e.userBId(), "FRIEND_ACCEPTED", e.conversationId(), e.userAId());
    }

    /** Người đã mời nhận FRIEND_DECLINED, kèm thông tin người từ chối. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onDeclined(FriendDeclined e) {
        push(e.requesterId(), "FRIEND_DECLINED", e.conversationId(), e.declinerId());
    }

    /** Gửi sự kiện {@code type} cho {@code recipientId}; {@code otherId} là người kia, được dựng thành thông tin hiển thị. */
    private void push(Long recipientId, String type, Long conversationId, Long otherId) {
        try {
            User other = users.findById(otherId).orElse(null);
            FriendUserResponse user = other == null ? new FriendUserResponse(otherId, "Người dùng", null)
                    : new FriendUserResponse(other.getId(), other.getDisplayName(), other.getAvatarUrl());
            messaging.convertAndSendToUser(String.valueOf(recipientId), QUEUE, FriendEvent.of(type, conversationId, user));
        } catch (RuntimeException ex) {
            log.warn("Không đẩy được sự kiện {} cho người dùng {}: {}", type, recipientId, ex.toString());
        }
    }
}

package com.pairup.friend.service;

import com.pairup.common.log.EventLog;
import com.pairup.friend.service.FriendService.FriendDeclined;
import com.pairup.friend.service.FriendService.FriendRemoved;
import com.pairup.friend.service.FriendService.FriendRequested;
import com.pairup.friend.service.FriendService.FriendsMade;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Ghi log các thay đổi quan hệ bạn bè: friend.requested (gửi lời mời), friend.accepted (thành bạn), friend.declined (từ chối), friend.removed (hủy bạn).
 * Chỉ chạy SAU KHI giao dịch commit (cùng cách với FriendEventPublisher), và là lớp riêng để ghi log không ảnh hưởng việc đẩy sự kiện xuống app.
 * Chỉ ghi mã người dùng và mã cuộc trò chuyện.
 */
@Component
public class FriendEventLogger {

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onRequested(FriendRequested e) {
        EventLog.info("friend.requested", "conversationId", e.conversationId(), "fromUserId", e.requesterId(), "toUserId", e.recipientId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onFriendsMade(FriendsMade e) {
        EventLog.info("friend.accepted", "conversationId", e.conversationId(), "userAId", e.userAId(), "userBId", e.userBId(), "byUserId", e.byUserId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onDeclined(FriendDeclined e) {
        EventLog.info("friend.declined", "conversationId", e.conversationId(), "declinerId", e.declinerId(), "requesterId", e.requesterId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onRemoved(FriendRemoved e) {
        EventLog.info("friend.removed", "conversationId", e.conversationId(), "byUserId", e.byUserId(), "otherUserId", e.otherUserId());
    }
}

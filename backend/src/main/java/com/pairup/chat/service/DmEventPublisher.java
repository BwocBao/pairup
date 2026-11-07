package com.pairup.chat.service;

import com.pairup.chat.dto.DmEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Đẩy sự kiện tin nhắn xuống app qua WebSocket (kênh riêng /user/queue/dm). Chỉ chạy SAU KHI giao dịch đã commit: nếu giao dịch
 * lưu tin bị hủy thì không có gì được đẩy. convertAndSendToUser tìm MỌI kết nối đang mở của người nhận (nhiều thiết bị cùng nhận).
 *
 * Người nhận ĐANG OFFLINE thì không nhận được tin này (WebSocket không lưu tin). Tin đã nằm trong CSDL, app lấy bù bằng
 * GET /api/conversations/{id}/messages?after=... khi nối lại. Người offline còn được báo bằng thông báo đẩy FCM
 * (xem NotificationPushPublisher: nghe cùng MessageSentEvent, chỉ gửi khi người nhận không có WebSocket đang mở).
 *
 * Lỗi đẩy (ví dụ kết nối vừa đứt) chỉ ghi log, không làm hỏng việc gửi tin (tin đã được lưu).
 */
@Component
public class DmEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(DmEventPublisher.class);
    private static final String QUEUE = "/queue/dm";

    private final SimpMessagingTemplate messaging;

    public DmEventPublisher(SimpMessagingTemplate messaging) {
        this.messaging = messaging;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onMessageSent(MessageSentEvent e) {
        if (!e.duplicate()) {
            push(e.recipientId(), DmEvent.message(e.message()));
        }
        push(e.message().senderId(), DmEvent.ack(e.message()));
    }

    /** Sửa hoặc thu hồi tin: báo cho CẢ HAI người (mọi thiết bị của họ), vì máy khác của người vừa bấm cũng phải cập nhật. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onMessageChanged(MessageChangedEvent e) {
        DmEvent event = e.deleted() ? DmEvent.deleted(e.message()) : DmEvent.edited(e.message());
        push(e.recipientId(), event);
        push(e.senderId(), event);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onMessagesRead(MessagesReadEvent e) {
        push(e.senderId(), DmEvent.read(e.conversationId(), e.readerId(), e.upToMessageId()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onTyping(TypingEvent e) {
        push(e.recipientId(), DmEvent.typing(e.conversationId(), e.typingUserId()));
    }

    private void push(Long userId, DmEvent event) {
        try {
            messaging.convertAndSendToUser(String.valueOf(userId), QUEUE, event);
        } catch (RuntimeException ex) {
            log.warn("Không đẩy được sự kiện {} cho người dùng {}: {}", event.type(), userId, ex.toString());
        }
    }
}

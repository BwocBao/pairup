package com.pairup.call.service;

import com.pairup.call.service.CallEvents.Accepted;
import com.pairup.call.service.CallEvents.Closed;
import com.pairup.call.service.CallEvents.Invited;
import com.pairup.common.log.EventLog;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Ghi log MỌI lần một cuộc gọi đổi trạng thái, để biết ai gọi ai, kết quả ra sao, kéo dài bao lâu (lọc theo {@code event="call.*"}). Nghe cùng các sự kiện
 * nội bộ với CallEventPublisher và cũng chỉ chạy SAU KHI giao dịch commit, nên log không bao giờ nói một việc mà database không có. Lớp riêng, không nằm
 * trong CallEventPublisher, để việc ghi log không bao giờ ảnh hưởng việc đẩy sự kiện xuống app (và ngược lại).
 *
 * Tên sự kiện: call.started (đổ chuông), call.accepted, và call.{rejected, cancelled, expired, ended} theo kiểu đóng. Chỉ ghi mã người và mã cuộc gọi, không ghi
 * mã vào phòng Agora hay token. Cuộc gọi bị đóng do quét nền (hết hạn, quá lâu) không có yêu cầu HTTP nên dòng log không có requestId, đúng như thực tế.
 */
@Component
public class CallEventLogger {

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onInvited(Invited e) {
        EventLog.info("call.started", "callId", e.callId(), "callerId", e.callerId(), "calleeId", e.calleeId(), "conversationId", e.conversationId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onAccepted(Accepted e) {
        EventLog.info("call.accepted", "callId", e.callId(), "callerId", e.callerId(), "calleeId", e.calleeId(), "conversationId", e.conversationId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onClosed(Closed e) {
        EventLog.info("call." + e.type().toLowerCase(java.util.Locale.ROOT), "callId", e.callId(), "callerId", e.callerId(), "calleeId", e.calleeId(),
                "conversationId", e.conversationId(), "durationSeconds", e.durationSeconds());
    }
}

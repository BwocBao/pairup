package com.pairup.chat.controller;

import com.pairup.chat.dto.DmSendRequest;
import com.pairup.chat.dto.DmTypingRequest;
import com.pairup.chat.service.MessageService;
import com.pairup.common.error.ApiException;
import com.pairup.common.error.ErrorResponse;
import com.pairup.realtime.security.StompPrincipal;
import java.security.Principal;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;

/**
 * Gửi tin nhắn riêng qua WebSocket: app gửi khung SEND tới /app/dm/send. Kết quả đến app qua kênh riêng /user/queue/dm:
 *   - người gửi nhận ACK (tin đã được ghi, kèm mã và giờ chính thức);
 *   - người nhận (nếu đang kết nối) nhận MESSAGE.
 *
 * LỖI nghiệp vụ (chặn, không thuộc cuộc trò chuyện, nội dung sai, gửi quá nhanh...) được báo riêng cho người gửi ở /user/queue/errors
 * dạng {code, message, details}; details.clientMsgId cho biết LỖI CỦA TIN NÀO để app đánh dấu tin đó gửi thất bại và cho thử lại.
 * Kết nối vẫn giữ nguyên. Tin có JSON hỏng hoặc sai kiểu thì StompErrorAdvice báo BAD_MESSAGE (không có clientMsgId).
 *
 * Người gửi luôn là người đã xác thực của kết nối (Principal), không lấy từ nội dung tin do app gửi.
 */
@Controller
public class DmWebSocketController {

    private final MessageService messageService;
    private final SimpMessagingTemplate messaging;

    public DmWebSocketController(MessageService messageService, SimpMessagingTemplate messaging) {
        this.messageService = messageService;
        this.messaging = messaging;
    }

    /** App báo đang nhập: /app/dm/typing {"conversationId":12}. Lỗi (không thuộc cuộc trò chuyện) báo ở /user/queue/errors như gửi tin. */
    @MessageMapping("/dm/typing")
    public void typing(Principal principal, @Payload DmTypingRequest request) {
        StompPrincipal user = (StompPrincipal) principal;
        try {
            messageService.typing(user.userId(), request == null ? null : request.conversationId());
        } catch (ApiException e) {
            messaging.convertAndSendToUser(user.getName(), "/queue/errors", new ErrorResponse(e.getCode(), e.getMessage(), null));
        }
    }

    /** App gửi tin: /app/dm/send. Lưu và đẩy tin do MessageService làm; ở đây chỉ bắt lỗi nghiệp vụ và báo riêng cho người gửi, kèm mã để app biết tin nào lỗi. */
    @MessageMapping("/dm/send")
    public void send(Principal principal, @Payload DmSendRequest request) {
        StompPrincipal user = (StompPrincipal) principal;
        try {
            messageService.send(user.userId(), request);        // kết quả đẩy qua DmEventPublisher sau khi lưu xong
        } catch (ApiException e) {
            // details.clientMsgId và details.conversationId cho app biết LỖI CỦA TIN NÀO (đánh dấu "gửi lỗi", chạm để gửi lại đúng mã cũ)
            Map<String, String> details = new LinkedHashMap<>();
            if (request.clientMsgId() != null) {
                details.put("clientMsgId", request.clientMsgId());
            }
            if (request.conversationId() != null) {
                details.put("conversationId", String.valueOf(request.conversationId()));
            }
            messaging.convertAndSendToUser(user.getName(), "/queue/errors",
                    new ErrorResponse(e.getCode(), e.getMessage(), details.isEmpty() ? null : details));
        }
    }
}

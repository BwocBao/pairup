package com.pairup.ai.controller;

import com.pairup.ai.dto.HintRequest;
import com.pairup.ai.dto.InterruptRequest;
import com.pairup.ai.dto.SayRequest;
import com.pairup.ai.hint.AiHintService;
import com.pairup.ai.realtime.AiEventPublisher;
import com.pairup.ai.service.AiConversationService;
import com.pairup.ai.service.AiConversationService.AiLimitReachedException;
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
 * Hội thoại với gia sư AI qua WebSocket. App gửi khung SEND tới {@code /app/ai/say} (nói), {@code /app/ai/interrupt} (ngắt), {@code /app/ai/hint} (gợi ý);
 * kết quả về kênh riêng {@code /user/queue/ai} (ACK, REPLY_SENTENCE, REPLY_END, CORRECTION, HINT, INTERRUPTED, LIMIT_REACHED, ERROR; xem {@link com.pairup.ai.dto.AiEvent}).
 *
 * LỖI nghiệp vụ (buổi không có, đã kết thúc, đang chờ AI đáp lượt trước, dữ liệu sai) báo riêng cho người gửi ở {@code /user/queue/errors}
 * dạng {code, message, details}; details.sessionId và details.clientTurnId cho app biết lỗi của lượt nào (bỏ bong bóng chat đó hoặc cho nói lại). Kết nối vẫn giữ.
 * Khung có JSON hỏng thì StompErrorAdvice báo BAD_MESSAGE. Người nói luôn là người đã xác thực của kết nối (Principal), không lấy từ nội dung khung.
 */
@Controller
public class AiWebSocketController {

    private final AiConversationService conversation;
    private final SimpMessagingTemplate messaging;
    private final AiEventPublisher events;
    private final AiHintService hints;

    public AiWebSocketController(AiConversationService conversation, SimpMessagingTemplate messaging, AiEventPublisher events, AiHintService hints) {
        this.conversation = conversation;
        this.messaging = messaging;
        this.events = events;
        this.hints = hints;
    }

    /** Người học nói một lượt: {@code /app/ai/say {"sessionId":"...","text":"...","sttConfidence":0.9,"speakingSeconds":4.2,"clientTurnId":"t-1"}}. */
    @MessageMapping("/ai/say")
    public void say(Principal principal, @Payload SayRequest request) {
        StompPrincipal user = (StompPrincipal) principal;
        try {
            conversation.say(user.userId(), request);        // ACK và lời đáp đẩy sau khi lưu xong (AiConversationService, AiChatWorker)
        } catch (AiLimitReachedException e) {
            // chạm giới hạn buổi: không phải lỗi mà là sự kiện LIMIT_REACHED; lượt vừa gửi không được nhận
            events.limitReached(user.userId(), request.sessionId(), e.reason(), request.clientTurnId());
        } catch (ApiException e) {
            sendError(user, e, request == null ? null : request.sessionId(), request == null ? null : request.clientTurnId());
        }
    }

    /** Người học bấm "Ngắt": {@code /app/ai/interrupt {"sessionId":"..."}}. Trả sự kiện INTERRUPTED (cancelled = true nếu đã hủy một lượt đang chờ gia sư). */
    @MessageMapping("/ai/interrupt")
    public void interrupt(Principal principal, @Payload InterruptRequest request) {
        StompPrincipal user = (StompPrincipal) principal;
        try {
            var cancelled = conversation.interrupt(user.userId(), request == null ? null : request.sessionId());
            events.interrupted(user.userId(), request.sessionId(), cancelled.orElse(null), cancelled.isPresent());
        } catch (ApiException e) {
            sendError(user, e, request == null ? null : request.sessionId(), null);
        }
    }

    /**
     * Người học bấm "Tôi nên nói gì?": {@code /app/ai/hint {"sessionId":"..."}}. Trả sự kiện HINT kèm tối đa 3 gợi ý (AI nghĩ theo câu gia sư vừa nói, hoặc mẫu câu của kịch bản
     * khi AI không dùng được). Chạy nền vì gọi AI có thể mất vài giây: sự kiện HINT đến sau, lỗi nghiệp vụ báo ở kênh lỗi như các việc khác.
     */
    @MessageMapping("/ai/hint")
    public void hint(Principal principal, @Payload HintRequest request) {
        StompPrincipal user = (StompPrincipal) principal;
        java.util.UUID sessionId = request == null ? null : request.sessionId();
        if (sessionId == null) {
            sendError(user, new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Thiếu mã buổi luyện (sessionId)"), null, null);
            return;
        }
        hints.hintAsync(user.userId(), sessionId, hint -> events.hint(user.userId(), sessionId, hint.source(), hint.suggestions()), e -> sendError(user, e, sessionId, null));
    }

    private void sendError(StompPrincipal user, ApiException e, java.util.UUID sessionId, String clientTurnId) {
        Map<String, String> details = new LinkedHashMap<>();
        if (sessionId != null) {
            details.put("sessionId", sessionId.toString());
        }
        if (clientTurnId != null) {
            details.put("clientTurnId", clientTurnId);
        }
        messaging.convertAndSendToUser(user.getName(), "/queue/errors",
                new ErrorResponse(e.getCode(), e.getMessage(), details.isEmpty() ? null : details));
    }
}

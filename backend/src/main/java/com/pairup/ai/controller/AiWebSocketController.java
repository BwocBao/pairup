package com.pairup.ai.controller;

import com.pairup.ai.dto.SayRequest;
import com.pairup.ai.service.AiConversationService;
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
 * Hội thoại với gia sư AI qua WebSocket. App gửi khung SEND tới {@code /app/ai/say}; kết quả về kênh riêng {@code /user/queue/ai}
 * (ACK, REPLY_SENTENCE, REPLY_END, ERROR; xem {@link com.pairup.ai.dto.AiEvent}).
 *
 * LỖI nghiệp vụ (buổi không có, đã kết thúc, đang chờ AI đáp lượt trước, dữ liệu sai) báo riêng cho người gửi ở {@code /user/queue/errors}
 * dạng {code, message, details}; details.sessionId và details.clientTurnId cho app biết lỗi của lượt nào (bỏ bong bóng chat đó hoặc cho nói lại). Kết nối vẫn giữ.
 * Khung có JSON hỏng thì StompErrorAdvice báo BAD_MESSAGE. Người nói luôn là người đã xác thực của kết nối (Principal), không lấy từ nội dung khung.
 */
@Controller
public class AiWebSocketController {

    private final AiConversationService conversation;
    private final SimpMessagingTemplate messaging;

    public AiWebSocketController(AiConversationService conversation, SimpMessagingTemplate messaging) {
        this.conversation = conversation;
        this.messaging = messaging;
    }

    /** Người học nói một lượt: {@code /app/ai/say {"sessionId":"...","text":"...","sttConfidence":0.9,"speakingSeconds":4.2,"clientTurnId":"t-1"}}. */
    @MessageMapping("/ai/say")
    public void say(Principal principal, @Payload SayRequest request) {
        StompPrincipal user = (StompPrincipal) principal;
        try {
            conversation.say(user.userId(), request);        // ACK và lời đáp đẩy sau khi lưu xong (AiConversationService, AiChatWorker)
        } catch (ApiException e) {
            Map<String, String> details = new LinkedHashMap<>();
            if (request != null && request.sessionId() != null) {
                details.put("sessionId", request.sessionId().toString());
            }
            if (request != null && request.clientTurnId() != null) {
                details.put("clientTurnId", request.clientTurnId());
            }
            messaging.convertAndSendToUser(user.getName(), "/queue/errors",
                    new ErrorResponse(e.getCode(), e.getMessage(), details.isEmpty() ? null : details));
        }
    }
}

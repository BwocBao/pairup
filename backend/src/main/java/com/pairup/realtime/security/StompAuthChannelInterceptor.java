package com.pairup.realtime.security;

import com.pairup.common.security.AuthPrincipal;
import com.pairup.common.security.JwtService;
import com.pairup.common.security.TokenRevocationService;
import com.pairup.realtime.service.WebSocketSessionRegistry;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;

/**
 * "Người gác cổng" của WebSocket: MỌI khung STOMP app gửi lên đều đi qua đây trước khi tới code xử lý. Đây là chỗ thay cho
 * JwtAuthFilter của HTTP (kết nối WebSocket chỉ có một lần bắt tay, không có header Authorization cho từng tin).
 *
 * LUỒNG:
 * 1. CONNECT (khung đầu tiên): đọc header "Authorization: Bearer <accessToken>" trong KHUNG CONNECT, kiểm tra bằng đúng
 *    JwtService và TokenRevocationService (Redis) đã dùng cho HTTP. Hợp lệ thì gắn StompPrincipal vào kết nối, ghi vào sổ
 *    (WebSocketSessionRegistry). Sai thì ném StompAuthException, Spring gửi khung ERROR và đóng kết nối.
 * 2. Mọi khung khác khi CHƯA CONNECT (không có người dùng): từ chối NOT_CONNECTED.
 * 3. SUBSCRIBE: chỉ cho đăng ký kênh mà một SubscriptionRule cho phép (mặc định chỉ "/user/queue/..." của chính mình).
 * 4. SEND: chỉ cho gửi tới "/app/..." (nơi code của server xử lý). Cấm gửi thẳng tới "/topic/..." hay "/queue/...", nếu không
 *    bộ phát tin sẽ phát nguyên tin đó cho mọi người đang nghe (app có thể giả mạo tin của server).
 * 5. DISCONNECT và nhịp tim: cho qua.
 *
 * Token KHÔNG đặt trên đường dẫn (/ws?token=...) vì đường dẫn bị ghi vào log; chỉ đặt trong header của khung CONNECT.
 */
@Component
public class StompAuthChannelInterceptor implements ChannelInterceptor {

    private static final String BEARER = "Bearer ";

    private final JwtService jwtService;
    private final TokenRevocationService revocation;
    private final WebSocketSessionRegistry registry;
    private final List<SubscriptionRule> subscriptionRules;
    private final int maxPerUser;

    public StompAuthChannelInterceptor(JwtService jwtService, TokenRevocationService revocation,
                                       WebSocketSessionRegistry registry, List<SubscriptionRule> subscriptionRules,
                                       @Value("${pairup.websocket.max-connections-per-user:5}") int maxPerUser) {
        this.jwtService = jwtService;
        this.revocation = revocation;
        this.registry = registry;
        this.subscriptionRules = subscriptionRules;
        this.maxPerUser = maxPerUser;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;                                         // nhịp tim hoặc tin nội bộ, không phải khung của app
        }
        StompCommand command = accessor.getCommand();

        if (command == StompCommand.CONNECT || command == StompCommand.STOMP) {
            authenticate(accessor);
            return message;
        }
        if (command == StompCommand.DISCONNECT) {
            return message;
        }
        if (!(accessor.getUser() instanceof StompPrincipal user)) {
            throw new StompAuthException("NOT_CONNECTED");
        }
        if (command == StompCommand.SUBSCRIBE) {
            authorizeSubscribe(user, accessor.getDestination());
        } else if (command == StompCommand.SEND) {
            authorizeSend(accessor.getDestination());
        }
        return message;
    }

    /**
     * Xác thực khung CONNECT. Mọi lý do thất bại đều báo CÙNG một mã UNAUTHORIZED (không cho biết token sai, hết hạn hay bị thu
     * hồi, giống nguyên tắc ở HTTP). Riêng việc mở quá nhiều kết nối báo mã riêng vì đó là lỗi hợp lệ của người dùng thật.
     */
    private void authenticate(StompHeaderAccessor accessor) {
        String header = accessor.getFirstNativeHeader("Authorization");
        if (header == null || !header.startsWith(BEARER)) {
            throw new StompAuthException("UNAUTHORIZED");
        }
        Optional<AuthPrincipal> auth = jwtService.parse(header.substring(BEARER.length()).trim())
                .filter(p -> !revocation.isRevoked(p));              // Redis chết thì ném lỗi: từ chối, không cho lọt (fail-closed)
        if (auth.isEmpty()) {
            throw new StompAuthException("UNAUTHORIZED");
        }
        if (!registry.tryRegister(accessor.getSessionId(), auth.get(), maxPerUser)) {
            throw new StompAuthException("TOO_MANY_CONNECTIONS");
        }
        // Gắn người dùng vào kết nối: từ đây mọi khung sau của kết nối này đều mang theo StompPrincipal
        accessor.setUser(new StompPrincipal(auth.get()));
    }

    private void authorizeSubscribe(StompPrincipal user, String destination) {
        boolean allowed = subscriptionRules.stream().anyMatch(rule -> rule.allows(user, destination));
        if (!allowed) {
            throw new StompAuthException("FORBIDDEN_DESTINATION");
        }
    }

    private void authorizeSend(String destination) {
        if (destination == null || !destination.startsWith("/app/")) {
            throw new StompAuthException("FORBIDDEN_DESTINATION");
        }
    }
}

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
 * LỚP BẢO VỆ GÁC CỔNG WEBSOCKET (Channel Interceptor)
 *
 * Khác với HTTP (mỗi request đều có Token), WebSocket chỉ mở cửa 1 lần duy nhất rồi duy trì kết nối.
 * Do đó, ta không dùng JwtAuthFilter của HTTP được. Class này đóng vai trò như một ông "Trưởng ban an ninh",
 * đứng chốt ở đường ống tin nhắn, xét hỏi MỌI khung tin (STOMP frame) mà App gửi lên trước khi cho vào Server.
 *
 * NGUYÊN TẮC BẢO MẬT QUAN TRỌNG:
 * Tuyệt đối không truyền Token trên URL (VD: ws://domain.com/ws?token=abc) vì URL sẽ bị ghi lại vào
 * lịch sử truy cập (Access Log) của Server/Nginx, hacker đọc log sẽ lấy được Token.
 * Chỉ gửi Token ẩn bên trong Header của khung lệnh CONNECT.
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

    /**
     * HÀM XÉT HỎI CHÍNH (Được gọi mỗi khi có 1 khung tin nhắn bay qua)
     */
    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);

        // 1. Nếu là nhịp tim (ping/pong) hoặc tin nội bộ server tự gửi cho nhau -> Cho qua luôn không xét hỏi
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }
        StompCommand command = accessor.getCommand();

        // 2. Lệnh CONNECT: App mới vào xin mở kết nối -> Yêu cầu trình Token, kiểm tra và gắn danh tính
        if (command == StompCommand.CONNECT || command == StompCommand.STOMP) {
            authenticate(accessor);
            return message;
        }

        // 3. Lệnh DISCONNECT: User chủ động xin ngắt kết nối -> Cho qua
        if (command == StompCommand.DISCONNECT) {
            return message;
        }

        // 4. KIỂM TRA ĐEO THẺ TÊN:
        // Trừ CONNECT và DISCONNECT, mọi lệnh khác (SEND, SUBSCRIBE...) đều bắt buộc phải có thẻ (StompPrincipal).
        // Thẻ này đã được cấp ở bước CONNECT bên trên. Ai chưa có thẻ mà dám đi lại trong hệ thống -> Đuổi!
        if (!(accessor.getUser() instanceof StompPrincipal user)) {
            throw new StompAuthException("NOT_CONNECTED");
        }

        // 5. Lệnh SUBSCRIBE: User xin đăng ký "nghe" một kênh nào đó
        if (command == StompCommand.SUBSCRIBE) {
            authorizeSubscribe(user, accessor.getDestination());
        }
        // 6. Lệnh SEND: User muốn gửi 1 tin nhắn
        else if (command == StompCommand.SEND) {
            authorizeSend(accessor.getDestination());
        }

        return message; // Vượt qua hết các vòng xét hỏi thì cho thư đi tiếp vào Controller xử lý
    }

    /**
     * QUY TRÌNH KIỂM TRA TOKEN (Dành riêng cho lệnh CONNECT)
     */
    private void authenticate(StompHeaderAccessor accessor) {
        // 1. Yêu cầu xuất trình Token từ Header
        String header = accessor.getFirstNativeHeader("Authorization");
        if (header == null || !header.startsWith(BEARER)) {
            throw new StompAuthException("UNAUTHORIZED");
        }

        // Lấy chuỗi Token (cắt bỏ chữ "Bearer ")
        String token = header.substring(BEARER.length()).trim();

        // 2. Kiểm tra Token: Giải mã xem có phải Token do mình cấp không + có bị hết hạn/chỉnh sửa không
        // Đồng thời check qua Redis (revocation) xem Token này có đang bị "cấm túc" (log out) không.
        // *Lưu ý Fail-closed: Nếu Redis sập, hàm filter sẽ văng lỗi -> từ chối luôn, thà giết lầm còn hơn bỏ sót.
        Optional<AuthPrincipal> auth = jwtService.parse(token)
                .filter(p -> !revocation.isRevoked(p));

        // Lỗi chung chung UNAUTHORIZED: Không cho hacker biết chính xác là thiếu token, sai token hay token bị thu hồi.
        if (auth.isEmpty()) {
            throw new StompAuthException("UNAUTHORIZED");
        }

        // 3. Kiểm tra số lượng thiết bị (VD: 1 user chỉ được đăng nhập trên tối đa 5 điện thoại cùng lúc)
        if (!registry.tryRegister(accessor.getSessionId(), auth.get(), maxPerUser)) {
            throw new StompAuthException("TOO_MANY_CONNECTIONS");
        }

        // 4. Cấp "Thẻ tên" (StompPrincipal):
        // Gắn danh tính user vào cái phiên kết nối (Session) này.
        // Từ nay về sau, user nhắn tin gì, server chỉ cần nhìn thẻ tên là biết ai gửi, không cần bắt gửi Token nữa.
        accessor.setUser(new StompPrincipal(auth.get()));
    }

    /**
     * KHÁM XÉT LỆNH SUBSCRIBE (Đăng ký nghe kênh)
     * Chống nghe lén: Ví dụ, User A (ID=1) chỉ được phép đăng ký nghe kênh /user/1/queue/messages.
     * Nếu User A cố tình đăng ký nghe kênh /user/2/queue/messages của User B -> Chặn ngay!
     * Việc được nghe kênh nào sẽ do danh sách các quy tắc (SubscriptionRule) quyết định.
     */
    private void authorizeSubscribe(StompPrincipal user, String destination) {
        boolean allowed = subscriptionRules.stream().anyMatch(rule -> rule.allows(user, destination));
        if (!allowed) {
            throw new StompAuthException("FORBIDDEN_DESTINATION");
        }
    }

    /**
     * KHÁM XÉT LỆNH SEND (Gửi tin)
     * Chống mạo danh hệ thống: Ép buộc App chỉ được gửi tin tới Code của Server (phải bắt đầu bằng /app/).
     * Sau đó Server sẽ tự xử lý, kiểm duyệt, lưu Database rồi mới phát đi.
     *
     * Nếu App múa rìu qua mắt thợ, gửi thẳng lên loa phường (/topic/) hoặc gửi thẳng vào hòm thư riêng
     * của người khác (/queue/) mà không qua /app/ -> Chặn ngay lập tức!
     */
    private void authorizeSend(String destination) {
        if (destination == null || !destination.startsWith("/app/")) {
            throw new StompAuthException("FORBIDDEN_DESTINATION");
        }
    }
}
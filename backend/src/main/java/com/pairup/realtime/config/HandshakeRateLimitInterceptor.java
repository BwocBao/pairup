package com.pairup.realtime.config;

import com.pairup.common.error.ApiException;
import com.pairup.common.ratelimit.RateLimiter;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

/**
 * Giới hạn số lần BẮT TAY WebSocket từ một địa chỉ IP (mặc định 60 lần mỗi phút). Mỗi lần bắt tay mở một kết nối thật tốn tài
 * nguyên server, kể cả khi sau đó xác thực thất bại; kẻ xấu có thể mở kết nối liên tục để làm cạn bộ nhớ hoặc dò. Vượt ngưỡng thì
 * trả 429 ngay ở bước bắt tay, chưa tạo kết nối.
 *
 * Dùng chung RateLimiter (Redis) với các API HTTP. Redis chết thì ném lỗi: bắt tay thất bại (đóng cửa khi lỗi).
 */
@Component
public class HandshakeRateLimitInterceptor implements HandshakeInterceptor {

    private final RateLimiter rateLimiter;
    private final int perMinute;

    public HandshakeRateLimitInterceptor(RateLimiter rateLimiter,
                                         @Value("${pairup.websocket.handshake-per-minute:60}") int perMinute) {
        this.rateLimiter = rateLimiter;
        this.perMinute = perMinute;
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler wsHandler,
                                   Map<String, Object> attributes) {
        InetSocketAddress remote = request.getRemoteAddress();
        String ip = remote == null ? "unknown" : remote.getAddress().getHostAddress();
        try {
            rateLimiter.check("rl:ws-handshake:ip:" + ip, perMinute, Duration.ofMinutes(1));
        } catch (ApiException e) {
            response.setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
            return false;                                           // từ chối bắt tay, không tạo kết nối
        }
        return true;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler wsHandler,
                               Exception exception) {
        // Không cần làm gì sau bắt tay
    }
}

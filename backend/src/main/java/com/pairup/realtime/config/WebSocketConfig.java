package com.pairup.realtime.config;

import com.pairup.realtime.security.StompAuthChannelInterceptor;
import com.pairup.realtime.service.WebSocketSessionRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

/**
 * Cấu hình WebSocket + STOMP. Toàn cảnh một tin đi qua hệ thống:
 *
 *   app ──(bắt tay HTTP GET /ws)──► HandshakeRateLimitInterceptor (giới hạn theo IP) ──► kết nối WebSocket mở
 *   app ──CONNECT──► StompAuthChannelInterceptor (kiểm tra JWT) ──► gắn người dùng vào kết nối
 *   app ──SEND /app/xxx──► hàm @MessageMapping("/xxx") trong controller ──► SimpMessagingTemplate
 *   server ──MESSAGE──► bộ phát tin (SimpleBroker, trong bộ nhớ) ──► app đã SUBSCRIBE kênh đó
 *
 * Quy ước tên kênh (destination):
 *   /app/...        app gửi tới CODE của server xử lý
 *   /user/queue/... tin RIÊNG cho một người (Spring tự gắn với người đã xác thực của kết nối)
 *   /topic/...      phát cho nhiều người (mặc định cấm đăng ký, mỗi chức năng tự khai báo quy tắc, xem SubscriptionRule)
 *
 * Bộ phát tin SimpleBroker nằm trong bộ nhớ một server, đủ cho một VPS. Muốn chạy nhiều server sau này chỉ cần đổi sang
 * enableStompBrokerRelay (RabbitMQ) ở đúng một chỗ này, các controller không phải sửa.
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private static final int MAX_MESSAGE_BYTES = 64 * 1024;          // một khung STOMP tối đa 64 KB, lớn hơn bị đóng kết nối

    private final StompAuthChannelInterceptor authInterceptor;
    private final HandshakeRateLimitInterceptor handshakeInterceptor;
    private final WebSocketSessionRegistry registry;
    private final String[] allowedOrigins;

    public WebSocketConfig(StompAuthChannelInterceptor authInterceptor, HandshakeRateLimitInterceptor handshakeInterceptor,
                           WebSocketSessionRegistry registry,
                           @Value("${pairup.websocket.allowed-origins:}") String[] allowedOrigins) {
        this.authInterceptor = authInterceptor;
        this.handshakeInterceptor = handshakeInterceptor;
        this.registry = registry;
        this.allowedOrigins = allowedOrigins;
    }

    /**
     * Lịch chạy riêng cho nhịp tim (heartbeat) của bộ phát tin: server gửi và chờ tín hiệu mỗi 10 giây để phát hiện kết nối chết
     * (điện thoại mất sóng không báo "tôi đóng kết nối"). Không có bộ lịch này thì heartbeat không chạy.
     */
    @Bean
    public ThreadPoolTaskScheduler wsHeartbeatScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("ws-heartbeat-");
        return scheduler;
    }

    /** Điểm nối WebSocket: ws://host/ws. Không dùng SockJS (chỉ cần cho trình duyệt rất cũ; app Android dùng WebSocket thuần). */
    @Override
    public void registerStompEndpoints(StompEndpointRegistry endpoints) {
        var endpoint = endpoints.addEndpoint("/ws").addInterceptors(handshakeInterceptor);
        // Mặc định Spring chỉ nhận trình duyệt cùng nguồn. App Android không gửi header Origin nên không bị ảnh hưởng.
        // Khi làm trang admin (React) ở tên miền khác thì khai báo tên miền đó ở pairup.websocket.allowed-origins.
        if (allowedOrigins.length > 0 && !allowedOrigins[0].isBlank()) {
            endpoint.setAllowedOriginPatterns(allowedOrigins);
        }
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry broker) {
        broker.enableSimpleBroker("/topic", "/queue")
                .setHeartbeatValue(new long[] {10_000, 10_000})
                .setTaskScheduler(wsHeartbeatScheduler());
        broker.setApplicationDestinationPrefixes("/app");
        broker.setUserDestinationPrefix("/user");
    }

    /** Gắn người gác cổng vào đường vào: mọi khung app gửi lên đều qua StompAuthChannelInterceptor. */
    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(authInterceptor);
    }

    /**
     * Giới hạn truyền tải và ghi nhận kết nối vật lý:
     * - kích thước khung, thời gian và bộ đệm gửi (một app đọc chậm không được làm server giữ bộ nhớ vô hạn);
     * - kết nối mở rồi mà im lặng không gửi CONNECT thì bị WebSocketSessionRegistry đóng sau 5 giây (cấu hình "time to first
     *   message" của Spring kiểm tra quá thưa nên không dùng);
     * - decorator: ghi mỗi kết nối vào sổ lúc mở và xóa lúc đóng (WebSocketSessionRegistry), để có cái mà đóng khi bị thu hồi.
     */
    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration transport) {
        transport.setMessageSizeLimit(MAX_MESSAGE_BYTES)
                .setSendTimeLimit(10_000)
                .setSendBufferSizeLimit(512 * 1024);
        transport.addDecoratorFactory(handler -> new WebSocketHandlerDecorator(handler) {
            @Override
            public void afterConnectionEstablished(WebSocketSession session) throws Exception {
                registry.socketOpened(session);
                super.afterConnectionEstablished(session);
            }

            @Override
            public void afterConnectionClosed(WebSocketSession session,
                                              org.springframework.web.socket.CloseStatus closeStatus) throws Exception {
                registry.socketClosed(session.getId());
                super.afterConnectionClosed(session, closeStatus);
            }
        });
    }

    /**
     * Mặc định máy chủ Tomcat chỉ nhận khung WebSocket tới 8 KB rồi tự đóng kết nối. Nâng lên bằng giới hạn của ta (64 KB) để tin
     * nhắn chat dài không bị cắt; quá 64 KB vẫn bị đóng (mã 1009), đúng ý.
     */
    @Bean
    public ServletServerContainerFactoryBean webSocketContainer() {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        container.setMaxTextMessageBufferSize(MAX_MESSAGE_BYTES);
        container.setMaxBinaryMessageBufferSize(MAX_MESSAGE_BYTES);
        return container;
    }
}

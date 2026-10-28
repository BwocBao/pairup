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
 * CẤU HÌNH WEBSOCKET & STOMP (Giao thức nhắn tin thời gian thực)
 *
 * [TOÀN CẢNH ĐƯỜNG ĐI CỦA MỘT TIN NHẮN]:
 * 1. Mở kết nối: App gọi HTTP GET /ws -> Bị chặn lại kiểm tra chống spam (HandshakeRateLimitInterceptor).
 * 2. Xác thực: App gửi lệnh CONNECT kèm Token -> StompAuthChannelInterceptor kiểm tra JWT hợp lệ mới cho vào.
 * 3. Gửi tin: App gửi tin vào đích "/app/chat" -> Chạy vào hàm @MessageMapping("/chat") trong Controller.
 * 4. Phát tin: Server dùng SimpleBroker phát tin xuống các app đang nghe (SUBSCRIBE).
 *
 * [QUY ƯỚC ĐỊA CHỈ (KÊNH)]:
 * - /app/...   : Kênh nhận tin từ App gửi LÊN Server.
 * - /user/...  : Kênh phát tin RIÊNG cho 1 user cụ thể (VD: người A nhắn cho người B).
 * - /topic/... : Kênh phát tin CHUNG cho nhiều người (VD: thông báo toàn hệ thống).
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    // Giới hạn 1 tin nhắn tối đa 64KB (64 * 1024 bytes). Tránh user gửi file/text quá to làm sập RAM.
    private static final int MAX_MESSAGE_BYTES = 64 * 1024;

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
     * BỘ ĐẾM NHỊP TIM (Heartbeat Scheduler)
     *
     * Tại sao ở đây chỉ cấu hình 1 luồng (PoolSize = 1)?
     * 1. Luồng "ws-heartbeat" này chỉ đóng vai trò như "Người quản đốc" cầm đồng hồ.
     *    Cứ đúng 10s, nó quét danh sách và ra lệnh: "Đến giờ gửi Ping kiểm tra rồi!".
     * 2. Nó KHÔNG tự tay gửi tin nhắn. Việc truyền tải dữ liệu qua mạng (Network I/O) nặng nhọc
     *    sẽ được ném cho "Đội quân Shipper" - tức là Thread Pool có sẵn của Tomcat (khoảng 200 luồng) xử lý.
     * 3. Nhờ vậy, chỉ với 1 luồng bấm giờ, Server dư sức quản lý nhịp tim cho hàng ngàn kết nối
     *    mà cực kỳ tiết kiệm RAM và không bị quá tải.
     */
    @Bean
    public ThreadPoolTaskScheduler wsHeartbeatScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        // Chỉ cần 1 luồng chạy ngầm để làm nhiệm vụ "bấm giờ" và "phân việc"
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

    /**
     * CẤU HÌNH BỘ TRUNG CHUYỂN TIN (Message Broker)
     */
    @Override
    public void configureMessageBroker(MessageBrokerRegistry broker) {
        // Bật 2 kênh phát tin mặc định. Kèm theo cấu hình Heartbeat 10 giây.
        broker.enableSimpleBroker("/topic", "/queue")
                .setHeartbeatValue(new long[] {10_000, 10_000})
                .setTaskScheduler(wsHeartbeatScheduler());

        // Tiền tố cho tin nhắn gửi lên Controller
        broker.setApplicationDestinationPrefixes("/app");
        // Tiền tố cho tin nhắn riêng tư
        broker.setUserDestinationPrefix("/user");
    }

    /**
     * GÁC CỔNG BẢO MẬT:
     * Bắt mọi khung tin nhắn STOMP phải đi qua StompAuthChannelInterceptor để check Token.
     */
    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(authInterceptor);
    }

    /**
     * CẤU HÌNH BỘ ĐỆM & THEO DÕI KẾT NỐI VẬT LÝ (Tầng thấp TCP/WebSocket)
     *
     * Giải quyết 2 bài toán lớn:
     * 1. Chống sập Server (Slow-read Attack): Ngăn chặn các App cố tình gửi/nhận tin
     *    nhỏ giọt siêu chậm để "ngâm" RAM của Server cho đến chết.
     * 2. Quản lý phiên (Session): Lắng nghe sự kiện mở/đóng kết nối vật lý để ghi sổ,
     *    nhờ đó Server mới có quyền chủ động "rút phích cắm" (kick/ban user) khi cần.
     */
    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration transport) {

        // --- 1. GIỚI HẠN ĐƯỜNG TRUYỀN ĐỂ BẢO VỆ RAM ---
        transport.setMessageSizeLimit(MAX_MESSAGE_BYTES)           // Cấm nhận 1 tin nhắn to vượt mức cho phép (VD: 64KB).
                .setSendTimeLimit(10_000)                          // Ép App phải nhận xong tin từ Server trong 10 giây, chậm hơn -> Cắt kết nối.
                .setSendBufferSizeLimit(512 * 1024);               // Hàng gửi đi bị ứ đọng chờ App nhận mà vượt 512KB -> Cắt kết nối ngay để giải phóng RAM.

        // --- 2. DECORATOR: LẮNG NGHE SỰ KIỆN ĐÓNG/MỞ KẾT NỐI ---
        // Bọc thêm 1 lớp vỏ (Decorator) bên ngoài Handler gốc để "nghe lén" sự kiện vật lý.
        transport.addDecoratorFactory(handler -> new WebSocketHandlerDecorator(handler) {

            @Override
            public void afterConnectionEstablished(WebSocketSession session) throws Exception {
                // Vừa mở kết nối thành công: Ghi danh ID session vào sổ (registry)
                registry.socketOpened(session);
                super.afterConnectionEstablished(session);
            }

            @Override
            public void afterConnectionClosed(WebSocketSession session,
                                              org.springframework.web.socket.CloseStatus closeStatus) throws Exception {
                // Kết nối bị đứt (rớt mạng, văng app): Gạch tên ID session khỏi sổ để dọn rác
                registry.socketClosed(session.getId());
                super.afterConnectionClosed(session, closeStatus);
            }
        });
    }

    /**
     * MỞ KHÓA GIỚI HẠN CỦA TOMCAT:
     * Mặc định Tomcat (Server chạy ngầm của Spring Boot) rụt rè chỉ cho phép tin nhắn WebSocket to tối đa 8KB.
     * Hàm này chọc thẳng vào Tomcat, ép nó phải cho phép nhận tin nhắn text/binary lên đến mức 64KB mà ta đã định.
     */
    @Bean
    public ServletServerContainerFactoryBean webSocketContainer() {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        container.setMaxTextMessageBufferSize(MAX_MESSAGE_BYTES);
        container.setMaxBinaryMessageBufferSize(MAX_MESSAGE_BYTES);
        return container;
    }
}

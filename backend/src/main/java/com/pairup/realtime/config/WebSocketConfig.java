package com.pairup.realtime.config;

import com.pairup.realtime.security.StompAuthChannelInterceptor;
import com.pairup.realtime.service.WebSocketSessionRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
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
     * BỘ BẤM GIỜ NHỊP TIM (Heartbeat Scheduler): MỘT luồng, chỉ để "đặt đồng hồ".
     *
     * Cứ 10 giây nó đánh thức SimpleBroker một lần để gửi nhịp tim cho các kết nối và kiểm tra kết nối nào im quá lâu. Việc của nó nhẹ và
     * ngắn nên một luồng là đủ. Việc GỬI khung nhịp tim xuống socket thì đi qua kênh ra và do nhóm luồng ws-msg- (bên dưới) làm,
     * không phải luồng này, cũng không phải nhóm luồng của Tomcat.
     *
     * LƯU Ý QUAN TRỌNG (đã từng gây lỗi): bean này cũng là một "AsyncTaskExecutor" theo định nghĩa của Spring. Spring Boot có quy tắc ngầm:
     * "nếu ứng dụng chỉ có ĐÚNG MỘT AsyncTaskExecutor thì dùng nó để xử lý TẤT CẢ tin STOMP vào và ra; nếu có nhiều cái thì chọn
     * cái tên applicationTaskExecutor". Trước đây đây là cái duy nhất nên mọi tin của mọi người dùng bị xếp hàng trên MỘT luồng này,
     * kể cả việc ghi database của tin nhắn. Vì vậy phải luôn có bean applicationTaskExecutor (bên dưới) và bộ lập lịch taskScheduler
     * (AsyncConfig). Test WebSocketThreadingTest canh việc này.
     */
    @Bean
    public ThreadPoolTaskScheduler wsHeartbeatScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("ws-heartbeat-");
        return scheduler;
    }

    /**
     * NHÓM LUỒNG XỬ LÝ TIN STOMP (vào và ra), tên "ws-msg-".
     *
     * Đường đi của một khung tin:
     *  - Vào: Tomcat nhận byte từ socket (luồng http-nio-...-exec) -> đưa vào kênh vào -> MỘT luồng ws-msg- chạy StompAuthChannelInterceptor
     *    rồi hàm @MessageMapping (ví dụ DmWebSocketController.send: kiểm tra, ghi PostgreSQL, gọi Redis).
     *  - Ra: SimpMessagingTemplate / broker đưa tin vào kênh ra -> một luồng ws-msg- ghi xuống socket của từng người nhận.
     * Nhờ vậy một tin chậm (ví dụ chờ database) chỉ chiếm một luồng, những người khác vẫn được phục vụ bởi các luồng còn lại.
     *
     * TÊN BEAN PHẢI GIỮ NGUYÊN "applicationTaskExecutor": Spring Boot chọn executor cho kênh STOMP theo đúng tên này (xem chú thích của
     * wsHeartbeatScheduler). Bean này cũng là executor mặc định của Spring MVC bất đồng bộ; việc gửi email dùng nhóm riêng (mailExecutor).
     *
     * THỨ TỰ XỬ LÝ: các khung tin được xử lý SONG SONG nên Spring không đảm bảo khung nào xong trước, kể cả hai khung liên tiếp của cùng một
     * kết nối (đây cũng là mặc định của Spring, không phải riêng ta). Hệ quả: hai tin chat gửi cách nhau chỉ vài mili giây có thể được ghi
     * theo thứ tự đảo. Không sao vì thứ tự thật là THỨ TỰ GHI (mã tin tăng dần do database cấp), cả hai người và app đều sắp theo mã tin
     * (xem docs/websocket.md mục 9); người dùng gõ tay thì không bao giờ nhanh đến mức đó. Đừng viết code giả định "tin gửi trước thì xử lý trước".
     *
     * Cỡ nhóm (pairup.websocket.executor.size, mặc định 8): xử lý một tin cần một kết nối database, nhóm kết nối chỉ có 10
     * (spring.datasource.hikari.maximum-pool-size, dùng chung với các API REST), nên không đặt quá lớn: nhiều luồng hơn số kết nối chỉ khiến
     * chúng chờ nhau. Hàng chờ có giới hạn (pairup.websocket.executor.queue, mặc định 1000): quá tải thật sự thì từ chối bớt chứ không
     * dồn vô hạn làm cạn bộ nhớ. Chỉ tăng sau khi ĐO (xem số luồng bận và độ trễ), không đoán.
     */
    @Bean(name = "applicationTaskExecutor")
    public ThreadPoolTaskExecutor applicationTaskExecutor(@Value("${pairup.websocket.executor.size:8}") int size,
                                                          @Value("${pairup.websocket.executor.queue:1000}") int queue) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(size);
        executor.setMaxPoolSize(size);          // lõi = tối đa: hàng chờ lấp đầy mới từ chối, không sinh thêm luồng
        executor.setQueueCapacity(queue);
        executor.setThreadNamePrefix("ws-msg-");
        return executor;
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

        // Tin server gửi xuống một app đến ĐÚNG THỨ TỰ gửi. Mặc định Spring xử lý tin ra song song nên hai tin gửi liên tiếp có thể đến đảo thứ tự;
        // với lời đáp của gia sư AI (REPLY_SENTENCE từng câu rồi REPLY_END) thứ tự câu là điều bắt buộc để app đọc đúng.
        // (Việc xử lý tin VÀO vẫn song song, xem applicationTaskExecutor.)
        broker.setPreservePublishOrder(true);

        // Tiền tố cho tin nhắn gửi lên Controller
        broker.setApplicationDestinationPrefixes("/app");
        // Tiền tố cho tin nhắn riêng tư
        broker.setUserDestinationPrefix("/user");
    }

    /**
     * GÁC CỔNG BẢO MẬT:
     * Bắt mọi khung tin nhắn STOMP phải đi qua StompAuthChannelInterceptor để check Token. Hàm kiểm tra này chạy trên luồng ws-msg-
     * (xem applicationTaskExecutor). KHÔNG gọi registration.taskExecutor()/executor() ở đây: Spring Boot đã chọn sẵn executor cho kênh,
     * và nếu ta đặt thêm thì dễ không có tác dụng (executor đã gán sẵn được ưu tiên). Muốn đổi cỡ nhóm luồng thì chỉnh bean
     * applicationTaskExecutor.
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

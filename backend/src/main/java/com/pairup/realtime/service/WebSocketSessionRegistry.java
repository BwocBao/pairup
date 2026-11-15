package com.pairup.realtime.service;

import com.pairup.common.security.AuthPrincipal;
import com.pairup.common.security.FamilyRevokedEvent;
import com.pairup.common.security.UserTokensRevokedEvent;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

/**
 * SỔ GHI DANH KẾT NỐI & ĐỘI TUẦN TRA ĐUỔI KHÁCH
 *
 * Quản lý vòng đời sống còn của các kết nối WebSocket.
 * Giải quyết bài toán: Token HTTP hết hạn sau 15 phút, nhưng kết nối WebSocket có thể cắm cả ngày.
 * Làm sao để đá User ra nếu họ bị cấm tài khoản, đổi mật khẩu, hoặc cắm máy quá lâu? -> Dùng Class này.
 */
@Component
public class WebSocketSessionRegistry {

    // Các mã lỗi tùy chỉnh báo về cho App biết lý do bị server "rút cáp"
    public static final CloseStatus REVOKED = new CloseStatus(4401, "REVOKED");       // Tài khoản bị đăng xuất/thu hồi
    public static final CloseStatus MAX_AGE = new CloseStatus(4408, "MAX_AGE");       // Ngồi lâu quá, yêu cầu kết nối lại để check Token mới
    public static final CloseStatus NO_CONNECT = new CloseStatus(4400, "NO_CONNECT"); // Chiếm chỗ mà không chịu đưa Token

    private static final Logger log = LoggerFactory.getLogger(WebSocketSessionRegistry.class);

    /** Lưu thông tin căn cước của một đường ống đã CONNECT thành công */
    public record Connection(String sessionId, long userId, UUID familyId, long tokenIssuedAtMs, Instant connectedAt) {}

    // Bộ nhớ RAM lưu trữ danh sách:
    private final ConcurrentMap<String, WebSocketSession> sockets = new ConcurrentHashMap<>(); // Tất cả người đang đứng trong sảnh (cả chưa trình thẻ)
    private final ConcurrentMap<String, Connection> connections = new ConcurrentHashMap<>();   // Chỉ những người đã trình thẻ thành công
    private final ConcurrentMap<String, Instant> openedAt = new ConcurrentHashMap<>();         // Ghi lại mốc thời gian bước vào sảnh

    private final Duration maxAge;
    private final Duration connectTimeout;
    private final ApplicationEventPublisher events;

    public WebSocketSessionRegistry(@Value("${pairup.websocket.max-connection-age:24h}") Duration maxAge,
                                    @Value("${pairup.websocket.connect-timeout:5s}") Duration connectTimeout,
                                    ApplicationEventPublisher events) {
        this.maxAge = maxAge;
        this.connectTimeout = connectTimeout;
        this.events = events;
    }

    // ==============================================================================
    // PHẦN 1: THEO DÕI CỬA RA VÀO (Ghi danh lúc vật lý kết nối & ngắt kết nối)
    // ==============================================================================

    /** Khách vừa mở ống kết nối vật lý (Chưa trình thẻ CONNECT). Ghi ngay thời gian vào sổ. */
    public void socketOpened(WebSocketSession socket) {
        sockets.put(socket.getId(), socket);
        openedAt.put(socket.getId(), Instant.now());
    }

    /** Khách đứt mạng hoặc tự thoát. Xóa mọi dấu vết để giải phóng RAM. */
    public void socketClosed(String sessionId) {
        sockets.remove(sessionId);
        Connection removed = connections.remove(sessionId);
        openedAt.remove(sessionId);
        // Kết nối CUỐI CÙNG của người này vừa đóng: báo "offline" (PresencePublisher chờ một lúc rồi mới báo cho bạn bè, phòng mạng chập chờn)
        if (removed != null && countOf(removed.userId()) == 0) {
            events.publishEvent(new PresenceChanged(removed.userId(), false));
        }
    }

    /**
     * GHI DANH KẾT NỐI VÀO SỔ (Nếu chưa vượt quá giới hạn thiết bị)
     *
     * Tại sao lại có chữ 'synchronized'?
     * Đây là chốt chặn chống lỗi Race Condition (Check-then-Act / Luồng chạy đua):
     *
     * Nếu không có 'synchronized', giả sử User đang cắm 4 thiết bị (giới hạn là 5):
     * - Thiết bị 5 và Thiết bị 6 cùng cắm vào ở ĐÚNG cùng 1 mili-giây.
     * - Cả 2 luồng đều đếm thấy 4 < 5 nên đều tưởng mình hợp lệ -> Cả 2 cùng ghi sổ.
     * - Hậu quả: User lách luật cắm được 6 thiết bị cùng lúc.
     *
     * Chữ 'synchronized' ép các luồng phải XẾP HÀNG từng cái một:
     * - Luồng 1 vào -> Đếm 4 -> Cho ghi (Số lượng tăng lên 5) -> Bước ra.
     * - Luồng 2 vào sau -> Đếm thấy đã là 5 -> Bị từ chối ngay lập tức (return false).
     */
    public synchronized boolean tryRegister(String sessionId, AuthPrincipal auth, int maxPerUser) {
        // Bước 1: Kiểm tra xem user này đã mở bao nhiêu kết nối rồi
        if (countOf(auth.userId()) >= maxPerUser) {
            return false; // Đã chạm mốc tối đa (VD: 5 thiết bị) -> Từ chối ghi sổ
        }

        // Bước 2: Chưa đủ mốc max -> Ghi danh kết nối này vào sổ quản lý RAM
        boolean firstConnection = countOf(auth.userId()) == 0;
        connections.put(sessionId, new Connection(
                sessionId,
                auth.userId(),
                auth.familyId(),
                auth.issuedAtMs(),
                Instant.now()
        ));
        if (firstConnection) {
            events.publishEvent(new PresenceChanged(auth.userId(), true));   // kết nối đầu tiên của người này: họ vừa online
        }

        return true; // Ghi sổ thành công
    }

    public long countOf(Long userId) {
        return connections.values().stream().filter(c -> c.userId() == userId.longValue()).count();
    }

    /** Người này có ít nhất một kết nối WebSocket đã CONNECT thành công không (dùng để biết "còn online" khi ghép cặp). */
    public boolean isOnline(Long userId) {
        return userId != null && countOf(userId) > 0;
    }

    public int size() {
        return connections.size();
    }

    /** Số NGƯỜI khác nhau đang có kết nối đã CONNECT (một người nhiều máy chỉ tính một). Chỉ đếm trên máy chủ này, đủ cho một máy chủ. */
    public long onlineUsers() {
        return connections.values().stream().mapToLong(Connection::userId).distinct().count();
    }

    // ==============================================================================
    // PHẦN 2: XỬ LÝ SỰ KIỆN ĐUỔI KHÁCH KHẨN CẤP (Revoked)
    // ==============================================================================

    /** Nghe lén sự kiện: Khi 1 thiết bị cụ thể (Family) bị đăng xuất. Tìm và ĐÓNG ngay đường ống của nó. */
    @EventListener
    public void onFamilyRevoked(FamilyRevokedEvent event) {
        connections.values().stream()
                .filter(c -> c.familyId().equals(event.familyId()))
                .forEach(c -> close(c.sessionId(), REVOKED));
    }

    /** Nghe lén sự kiện: Đổi mật khẩu hoặc Đăng xuất toàn bộ. Tìm và ĐÓNG mọi kết nối cũ của người này. */
    @EventListener
    public void onUserTokensRevoked(UserTokensRevokedEvent event) {
        connections.values().stream()
                // Chỉ đá văng những kết nối dùng Token "cũ" (cấp trước thời điểm đổi mật khẩu)
                .filter(c -> c.userId() == event.userId().longValue() && c.tokenIssuedAtMs() < event.issuedBeforeMs())
                .forEach(c -> close(c.sessionId(), REVOKED));
    }

    // ==============================================================================
    // PHẦN 3: ĐỘI TUẦN TRA QUYÉT DỌN ĐỊNH KỲ (@Scheduled)
    // ==============================================================================

    /** Đội tuần tra 1 phút đi 1 vòng. Ai ngồi lỳ quá 24h (maxAge) thì rút cáp bắt kết nối lại. */
    @Scheduled(fixedDelayString = "${pairup.websocket.sweep-interval:PT1M}", initialDelayString = "${pairup.websocket.sweep-interval:PT1M}")
    public void sweep() {
        closeExpired(Instant.now());
    }

    public void closeExpired(Instant now) {
        connections.values().stream()
                .filter(c -> !c.connectedAt().plus(maxAge).isAfter(now))
                .forEach(c -> close(c.sessionId(), MAX_AGE));
    }

    /**
     * Đội bảo vệ cửa: Cứ 2 giây chớp mắt 1 lần.
     * Tên nào đã nối vật lý vào tòa nhà quá 5 giây mà không chịu trình Token (CONNECT) -> Đá ra ngoài.
     * (Chống hacker cắm hàng ngàn kết nối rác để làm treo RAM server).
     */
    @Scheduled(fixedDelayString = "${pairup.websocket.connect-check-interval:PT2S}",
            initialDelayString = "${pairup.websocket.connect-check-interval:PT2S}")
    public void sweepUnauthenticated() {
        closeUnauthenticated(Instant.now());
    }

    public void closeUnauthenticated(Instant now) {
        openedAt.forEach((sessionId, opened) -> {
            if (!connections.containsKey(sessionId) && !opened.plus(connectTimeout).isAfter(now)) {
                close(sessionId, NO_CONNECT);
            }
        });
    }

    // ==============================================================================
    // PHẦN 4: THAO TÁC CƠ BẮP (Rút phích cắm thực sự)
    // ==============================================================================

    /** Hàm tiện ích để thực sự ngắt kết nối WebSocket vật lý */
    private void close(String sessionId, CloseStatus status) {
        WebSocketSession socket = sockets.get(sessionId);
        if (socket == null || !socket.isOpen()) {
            return;
        }
        try {
            socket.close(status); // Cắt mạng và ném mã lỗi vào mặt App
        } catch (IOException | RuntimeException e) {
            log.warn("Không đóng được kết nối WebSocket {}: {}", sessionId, e.getMessage());
        }
    }
}
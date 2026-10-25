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
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

/**
 * SỔ GHI các kết nối WebSocket đang mở, để server ĐÓNG kết nối đúng lúc. Đây là phần "D" và "tuổi tối đa 24 giờ" của thiết kế:
 *
 * - Token chỉ được kiểm tra MỘT LẦN lúc CONNECT, mà kết nối có thể mở hàng giờ. Nên khi đăng xuất / đăng xuất mọi thiết bị /
 *   đổi mật khẩu / quên mật khẩu / phát hiện dùng lại refresh token (TokenRevocationService phát sự kiện), ta tìm và ĐÓNG ngay
 *   các kết nối của thiết bị hoặc người đó, không chờ chúng tự hết hạn.
 * - Mỗi kết nối sống tối đa {@code pairup.websocket.max-connection-age} (mặc định 24 giờ) rồi bị đóng để buộc nối lại
 *   (nối lại là kiểm tra token mới). Việc dọn chạy định kỳ mỗi phút.
 * - Giới hạn số kết nối của một người (mặc định 5) để một tài khoản không mở hàng nghìn kết nối làm cạn bộ nhớ.
 *
 * Mã đóng (CloseStatus) do ta đặt để app biết phải làm gì:
 *   4400 NO_CONNECT : mở kết nối rồi không gửi CONNECT kịp (lỗi lập trình của app, hoặc kẻ mở kết nối treo).
 *   4401 REVOKED : phiên bị thu hồi. KHÔNG nối lại bằng token cũ; làm mới token (POST /api/auth/refresh) hoặc đăng nhập lại.
 *   4408 MAX_AGE : kết nối đủ tuổi. Cứ nối lại bình thường bằng token còn hạn.
 *
 * Giới hạn đã biết: sổ nằm trong bộ nhớ của MỘT server. Chạy nhiều server thì phải báo chéo giữa chúng (ví dụ Redis pub/sub);
 * hiện chỉ có một VPS nên chưa cần.
 */
@Component
public class WebSocketSessionRegistry {

    public static final CloseStatus REVOKED = new CloseStatus(4401, "REVOKED");
    public static final CloseStatus MAX_AGE = new CloseStatus(4408, "MAX_AGE");
    public static final CloseStatus NO_CONNECT = new CloseStatus(4400, "NO_CONNECT");

    private static final Logger log = LoggerFactory.getLogger(WebSocketSessionRegistry.class);

    /** Thông tin một kết nối ĐÃ xác thực. issuedAtMs là lúc cấp access token dùng để CONNECT (so với mốc thu hồi theo người). */
    public record Connection(String sessionId, long userId, UUID familyId, long tokenIssuedAtMs, Instant connectedAt) {
    }

    /** Mọi kết nối vật lý (kể cả chưa gửi CONNECT): để có cái mà đóng. */
    private final ConcurrentMap<String, WebSocketSession> sockets = new ConcurrentHashMap<>();
    /** Chỉ các kết nối đã CONNECT thành công. */
    private final ConcurrentMap<String, Connection> connections = new ConcurrentHashMap<>();

    /** Lúc mỗi kết nối vật lý được mở: để đóng kết nối mở rồi mà im lặng, không chịu gửi CONNECT. */
    private final ConcurrentMap<String, Instant> openedAt = new ConcurrentHashMap<>();

    private final Duration maxAge;
    private final Duration connectTimeout;

    public WebSocketSessionRegistry(@Value("${pairup.websocket.max-connection-age:24h}") Duration maxAge,
                                    @Value("${pairup.websocket.connect-timeout:5s}") Duration connectTimeout) {
        this.maxAge = maxAge;
        this.connectTimeout = connectTimeout;
    }

    // ------------------------------------------------------------------ ghi nhận mở / đóng

    /** Gọi khi một kết nối WebSocket vừa được thiết lập (bước bắt tay xong, chưa xác thực). */
    public void socketOpened(WebSocketSession socket) {
        sockets.put(socket.getId(), socket);
        openedAt.put(socket.getId(), Instant.now());
    }

    /** Gọi khi một kết nối đã đóng, dù ai đóng. Xóa mọi dấu vết để sổ không phình mãi. */
    public void socketClosed(String sessionId) {
        sockets.remove(sessionId);
        connections.remove(sessionId);
        openedAt.remove(sessionId);
    }

    /**
     * Ghi nhận kết nối này thuộc về người vừa xác thực, NẾU người đó chưa vượt giới hạn số kết nối. Trả false nếu vượt (kết nối
     * không được ghi). synchronized để hai kết nối mới của cùng một người đến cùng lúc không cùng lọt qua mốc giới hạn.
     */
    public synchronized boolean tryRegister(String sessionId, AuthPrincipal auth, int maxPerUser) {
        if (countOf(auth.userId()) >= maxPerUser) {
            return false;
        }
        connections.put(sessionId, new Connection(sessionId, auth.userId(), auth.familyId(), auth.issuedAtMs(), Instant.now()));
        return true;
    }

    public long countOf(Long userId) {
        return connections.values().stream().filter(c -> c.userId() == userId.longValue()).count();
    }

    /** Số kết nối đã xác thực đang mở (dùng cho theo dõi và test). */
    public int size() {
        return connections.size();
    }

    // ------------------------------------------------------------------ đóng khi bị thu hồi

    /** Một thiết bị bị thu hồi (đăng xuất thiết bị, dùng lại refresh token...): đóng mọi kết nối của họ đó. */
    @EventListener
    public void onFamilyRevoked(FamilyRevokedEvent event) {
        connections.values().stream()
                .filter(c -> c.familyId().equals(event.familyId()))
                .forEach(c -> close(c.sessionId(), REVOKED));
    }

    /**
     * Mọi token của một người cấp TRƯỚC một mốc bị thu hồi: đóng các kết nối của người đó mà token mở kết nối cấp trước mốc.
     * Dùng "<" (nhỏ hơn hẳn) giống TokenRevocationService.isRevoked, nên kết nối vừa mở bằng token mới cấp sau khi đổi mật khẩu
     * không bị đóng nhầm.
     */
    @EventListener
    public void onUserTokensRevoked(UserTokensRevokedEvent event) {
        connections.values().stream()
                .filter(c -> c.userId() == event.userId().longValue() && c.tokenIssuedAtMs() < event.issuedBeforeMs())
                .forEach(c -> close(c.sessionId(), REVOKED));
    }

    // ------------------------------------------------------------------ tuổi tối đa

    /** Dọn định kỳ: đóng các kết nối đã sống quá tuổi tối đa. */
    @Scheduled(fixedDelayString = "${pairup.websocket.sweep-interval:PT1M}", initialDelayString = "${pairup.websocket.sweep-interval:PT1M}")
    public void sweep() {
        closeExpired(Instant.now());
    }

    /** Đóng các kết nối có tuổi (tính tới {@code now}) từ mức tối đa trở lên. Tách riêng để test truyền giờ giả, khỏi phải chờ 24 giờ. */
    public void closeExpired(Instant now) {
        connections.values().stream()
                .filter(c -> !c.connectedAt().plus(maxAge).isAfter(now))
                .forEach(c -> close(c.sessionId(), MAX_AGE));
    }

    // ------------------------------------------------------------------ kết nối im lặng

    /**
     * Dọn định kỳ (mỗi 2 giây): đóng kết nối đã mở quá {@code connect-timeout} (mặc định 5 giây) mà vẫn CHƯA xác thực.
     * Chặn kẻ mở thật nhiều kết nối rồi để treo cho tốn bộ nhớ. Tự làm vì cấu hình "time to first message" của Spring chỉ kiểm tra
     * thưa (khoảng mỗi phút) nên không đóng đúng hạn. App thật gửi CONNECT ngay sau khi bắt tay nên không bao giờ chạm mốc này.
     */
    @Scheduled(fixedDelayString = "${pairup.websocket.connect-check-interval:PT2S}",
            initialDelayString = "${pairup.websocket.connect-check-interval:PT2S}")
    public void sweepUnauthenticated() {
        closeUnauthenticated(Instant.now());
    }

    /** Tách riêng để test truyền giờ giả. */
    public void closeUnauthenticated(Instant now) {
        openedAt.forEach((sessionId, opened) -> {
            if (!connections.containsKey(sessionId) && !opened.plus(connectTimeout).isAfter(now)) {
                close(sessionId, NO_CONNECT);
            }
        });
    }

    // ------------------------------------------------------------------ chung

    private void close(String sessionId, CloseStatus status) {
        WebSocketSession socket = sockets.get(sessionId);
        if (socket == null || !socket.isOpen()) {
            return;
        }
        try {
            socket.close(status);
        } catch (IOException | RuntimeException e) {
            // Việc đóng một kết nối hỏng không được làm hỏng yêu cầu đăng xuất đang chạy (sự kiện chạy cùng luồng yêu cầu)
            log.warn("Không đóng được kết nối WebSocket {}: {}", sessionId, e.getMessage());
        }
    }
}

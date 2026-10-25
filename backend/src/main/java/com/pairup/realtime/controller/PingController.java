package com.pairup.realtime.controller;

import com.pairup.common.error.ApiException;
import com.pairup.realtime.dto.PingMessage;
import com.pairup.realtime.dto.PongMessage;
import com.pairup.realtime.security.StompPrincipal;
import java.security.Principal;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.stereotype.Controller;

/**
 * Kênh KIỂM TRA ĐƯỜNG TRUYỀN (Ping - Pong) của hệ thống WebSocket.
 * Đây là bài test "Hello World" để đảm bảo kết nối 2 chiều đang hoạt động trơn tru.
 *
 * KIẾN TRÚC ĐỊNH TUYẾN STOMP (Routing):
 * - @MessageMapping("/ping"): Đón lõng các khung tin STOMP gửi tới đích "/app/ping".
 * - @SendToUser: Cơ chế dội tin riêng biệt (Unicast). Tránh việc 1 thiết bị Ping,
 *   nhưng mọi thiết bị khác (cùng đăng nhập 1 tài khoản) đều bị réo tên (Broadcast).
 */
@Controller
public class PingController {

    // Giới hạn độ dài tiếng vọng để bảo vệ băng thông
    private static final int MAX_ECHO = 200;

    /**
     * Xử lý tín hiệu thử kết nối (Ping) từ Frontend.
     *
     * LẬP TRÌNH PHÒNG THỦ (Defensive Programming):
     * 1. Bảo mật định danh: Bóc tách `userId` từ `Principal` (đã được Server chứng thực
     *    lúc mở kết nối). Tuyệt đối không lấy `userId` từ Frontend gửi lên để chống giả mạo.
     * 2. Chống sập luồng mạng: Đặt `@Payload(required = false)` cho phép gửi gói tin rỗng,
     *    giúp Spring không ném Exception làm ngắt kết nối oan uổng.
     * 3. Chống Tấn công DoS: Giới hạn MAX_ECHO chặn đứng kịch bản hacker spam các chuỗi
     *    dài hàng Megabyte bắt Server phải "vọng" lại làm nghẽn cổ chai mạng.
     * 4. Định tuyến chính xác: `broadcast = false` đảm bảo gói Pong chỉ bay về đúng
     *    cái tab/thiết bị vừa gửi Ping, không bay nhầm sang các tab khác của cùng user.
     */
    @MessageMapping("/ping")
    @SendToUser(destinations = "/queue/pong", broadcast = false)
    public PongMessage ping(Principal principal, @Payload(required = false) PingMessage ping) {
        String echo = ping == null ? null : ping.echo();

        // Chốt chặn an ninh: Độ dài gói tin
        if (echo != null && echo.length() > MAX_ECHO) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "echo tối đa " + MAX_ECHO + " ký tự");
        }

        return new PongMessage(((StompPrincipal) principal).userId(), Instant.now(), echo);
    }
}
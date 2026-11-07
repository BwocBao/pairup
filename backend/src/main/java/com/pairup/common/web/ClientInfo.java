package com.pairup.common.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Thông tin của yêu cầu HTTP đang xử lý: địa chỉ IP và User-Agent. Dùng khi mở phiên đăng nhập để ghi lại thiết bị và nơi đăng nhập (chỉ admin xem),
 * lấy từ yêu cầu hiện tại thay vì truyền qua từng hàm. Ngoài một yêu cầu HTTP (luồng nền, WebSocket) thì trả {@link #NONE} (cả hai giá trị rỗng).
 * Đằng sau Nginx, IP thật nằm trong {@code getRemoteAddr()} nhờ {@code server.forward-headers-strategy = framework}.
 */
public record ClientInfo(String ip, String userAgent) {

    public static final ClientInfo NONE = new ClientInfo(null, null);

    private static final int MAX_USER_AGENT = 255;

    /** Thông tin của yêu cầu HTTP đang chạy trên luồng này; {@link #NONE} nếu không có. */
    public static ClientInfo current() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (!(attributes instanceof ServletRequestAttributes servlet)) {
            return NONE;
        }
        HttpServletRequest request = servlet.getRequest();
        String agent = request.getHeader("User-Agent");
        if (agent != null && agent.length() > MAX_USER_AGENT) {
            agent = agent.substring(0, MAX_USER_AGENT);
        }
        return new ClientInfo(request.getRemoteAddr(), agent);
    }
}

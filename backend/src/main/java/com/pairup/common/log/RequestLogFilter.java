package com.pairup.common.log;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Bộ lọc ngoài cùng của backend, làm hai việc cho MỌI yêu cầu HTTP:
 *
 * 1. MÃ YÊU CẦU (requestId). Mỗi yêu cầu có một mã; mã được gắn vào MDC của luồng đang xử lý nên MỌI dòng log phát sinh trong yêu cầu đó (kể cả lỗi
 *    và sự kiện nghiệp vụ ở bất kỳ tầng nào) tự mang mã này, và lọc theo mã là thấy trọn hành trình của yêu cầu. Mã lấy từ header {@code X-Request-Id}
 *    nếu có và hợp lệ (nginx đặt sẵn bằng {@code $request_id}, nên dòng log của nginx và của backend khớp mã), không thì tự sinh. Mã cũng được trả về
 *    cho client trong header {@code X-Request-Id}: người dùng báo lỗi kèm mã này thì tìm ra đúng yêu cầu.
 *    Mã đến từ ngoài nên chỉ nhận chữ, số, dấu chấm, gạch dưới, gạch nối dài 8 đến 64 ký tự; sai thì bỏ và tự sinh (chống chèn dòng log giả).
 *
 * 2. NHẬT KÝ TRUY CẬP. Khi yêu cầu xong ghi MỘT dòng: phương thức, đường dẫn (KHÔNG kèm query, vì query có thể chứa dữ liệu nhạy cảm), mã trạng thái, thời gian
 *    xử lý, và mã lỗi nghiệp vụ nếu có (INVALID_CREDENTIALS...). Người dùng (userId, do JwtAuthFilter ghi vào MDC) và IP nằm sẵn trong MDC. Mức INFO với
 *    mã dưới 500, WARN với 5xx. Không ghi /actuator (kiểm tra sức khỏe gọi liên tục).
 *    Chỉ ghi, không ghi nội dung yêu cầu hay phản hồi (có thể chứa mật khẩu, token, tin nhắn).
 *
 * Chạy TRƯỚC chuỗi bộ lọc bảo mật (thứ tự gần cao nhất, sau bộ lọc xử lý header X-Forwarded-* nên IP đã là IP thật) để bao trọn cả yêu cầu bị chặn 401.
 * MDC được dọn trong finally để luồng (Tomcat tái sử dụng luồng) không mang mã của yêu cầu này sang yêu cầu khác.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RequestLogFilter extends OncePerRequestFilter {

    /** Tên header mang mã yêu cầu (vào và ra). */
    public static final String HEADER = "X-Request-Id";
    /** Khóa trong MDC. */
    public static final String MDC_REQUEST_ID = "requestId";
    public static final String MDC_USER_ID = "userId";
    public static final String MDC_IP = "ip";
    /** Thuộc tính của yêu cầu mà GlobalExceptionHandler đặt khi trả lỗi nghiệp vụ, để dòng nhật ký truy cập ghi được mã lỗi. */
    public static final String ERROR_CODE_ATTRIBUTE = "pairup.errorCode";

    private static final Pattern VALID_ID = Pattern.compile("[A-Za-z0-9._-]{8,64}");
    private static final int MAX_PATH = 200;
    private static final Logger ACCESS = LoggerFactory.getLogger("pairup.access");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String incoming = request.getHeader(HEADER);
        String requestId = incoming != null && VALID_ID.matcher(incoming).matches() ? incoming : newId();
        MDC.put(MDC_REQUEST_ID, requestId);
        MDC.put(MDC_IP, request.getRemoteAddr());
        response.setHeader(HEADER, requestId);

        long start = System.nanoTime();
        int status = 500;   // nếu chain ném ngoại lệ ra tận đây thì container sẽ trả 500
        try {
            chain.doFilter(request, response);
            status = response.getStatus();
        } finally {
            try {
                logAccess(request, status, (System.nanoTime() - start) / 1_000_000);
            } finally {
                MDC.remove(MDC_REQUEST_ID);
                MDC.remove(MDC_IP);
                MDC.remove(MDC_USER_ID);
            }
        }
    }

    private static void logAccess(HttpServletRequest request, int status, long durationMs) {
        String path = request.getRequestURI();
        if (path.startsWith("/actuator")) {
            return;
        }
        if (path.length() > MAX_PATH) {
            path = path.substring(0, MAX_PATH);
        }
        Object code = request.getAttribute(ERROR_CODE_ATTRIBUTE);
        var builder = status >= 500 ? ACCESS.atWarn() : ACCESS.atInfo();
        builder = builder.addKeyValue("event", "http.request")
                .addKeyValue("method", request.getMethod())
                .addKeyValue("path", path)
                .addKeyValue("status", status)
                .addKeyValue("durationMs", durationMs);
        if (code != null) {
            builder = builder.addKeyValue("errorCode", code.toString());
        }
        builder.log("{} {} {} {}ms{}", request.getMethod(), path, status, durationMs, code == null ? "" : " " + code);
    }

    private static String newId() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}

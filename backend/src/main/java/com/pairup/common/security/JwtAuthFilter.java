package com.pairup.common.security;

import com.pairup.common.error.ErrorResponse;
import com.pairup.common.log.RequestLogFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Bộ lọc đọc access token. MỌI yêu cầu đi qua đây trước khi tới controller. Luồng:
 * 1. Có header "Authorization: Bearer <token>"? Không có thì bỏ qua (yêu cầu coi như chưa đăng nhập).
 * 2. Có thì nhờ JwtService kiểm tra chữ ký và hạn dùng. Token sai hoặc hết hạn cũng bỏ qua.
 * 3. Token đúng chữ ký thì hỏi TokenRevocationService (Redis) xem nó đã bị thu hồi chưa
 *    (đăng xuất, đăng xuất mọi thiết bị, phát hiện dùng lại refresh token...). Bị thu hồi cũng bỏ qua.
 *    Nếu Redis không trả lời (không biết token đã thu hồi chưa) thì trả 500 INTERNAL_ERROR ngay tại đây (đóng cửa khi lỗi).
 * 4. Token hợp lệ và chưa bị thu hồi thì "ghi tên" người dùng (AuthPrincipal) vào SecurityContext. Từ đó
 *    controller nhận được người dùng qua @AuthenticationPrincipal, và Spring Security biết yêu cầu đã đăng nhập.
 * 5. Luôn gọi chain.doFilter để yêu cầu đi tiếp. Việc chặn (trả 401) KHÔNG làm ở đây mà do SecurityConfig:
 *    đường nào đòi đăng nhập mà SecurityContext trống thì bị 401.
 *
 * Lưu ý: KHÔNG gắn @Component lên class này. Spring Boot sẽ tự đăng ký nó một lần nữa và bộ lọc chạy hai lần.
 * Ta tạo nó bằng new trong SecurityConfig.
 */
public class JwtAuthFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthFilter.class);
    private static final String BEARER = "Bearer ";

    private final JwtService jwtService;
    private final TokenRevocationService revocation;

    public JwtAuthFilter(JwtService jwtService, TokenRevocationService revocation) {
        this.jwtService = jwtService;
        this.revocation = revocation;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(BEARER)) {
            try {
                jwtService.parse(header.substring(BEARER.length()).trim())
                        .filter(principal -> !revocation.isRevoked(principal))   // đã thu hồi thì coi như chưa đăng nhập
                        .ifPresent(principal -> {
                            var auth = new UsernamePasswordAuthenticationToken(
                                    principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + principal.role())));
                            SecurityContextHolder.getContext().setAuthentication(auth);
                            // Ghi người dùng vào MDC để mọi dòng log của yêu cầu này mang userId (RequestLogFilter dọn MDC khi yêu cầu xong)
                            MDC.put(RequestLogFilter.MDC_USER_ID, String.valueOf(principal.userId()));
                        });
            } catch (DataAccessException e) {
                // Redis không trả lời nên KHÔNG biết token đã bị thu hồi chưa. Đóng cửa khi lỗi (fail-closed): trả 500,
                // không được cho qua (sẽ lọt token đã thu hồi) và cũng không được biến thành 401 (app sẽ tưởng phiên
                // hết hạn và đăng xuất người dùng oan). Tự trả JSON đúng định dạng ErrorResponse vì lỗi ở bộ lọc không
                // đi qua GlobalExceptionHandler (nếu để lỗi bay ra, Spring trả JSON mặc định không có "code").
                // Chỉ bao đoạn đọc token này, KHÔNG bao chain.doFilter: lỗi ở controller phía sau không thuộc việc này.
                log.error("Không kiểm tra được thu hồi token (Redis lỗi), trả 500", e);
                SecurityContextHolder.clearContext();
                writeInternalError(response);
                return;
            }
        }
        chain.doFilter(request, response);
    }

    /** Ghi {"code":"INTERNAL_ERROR","message":...,"details":null} kèm mã 500. Nội dung cố định, không có ký tự cần thoát. */
    private static void writeInternalError(HttpServletResponse response) throws IOException {
        if (response.isCommitted()) {
            return;
        }
        response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"code\":\"" + ErrorResponse.INTERNAL_ERROR_CODE + "\",\"message\":\""
                + ErrorResponse.INTERNAL_ERROR_MESSAGE + "\",\"details\":null}");
    }
}

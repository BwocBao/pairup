package com.pairup.common.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpHeaders;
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
 * 4. Token hợp lệ và chưa bị thu hồi thì "ghi tên" người dùng (AuthPrincipal) vào SecurityContext. Từ đó
 *    controller nhận được người dùng qua @AuthenticationPrincipal, và Spring Security biết yêu cầu đã đăng nhập.
 * 5. Luôn gọi chain.doFilter để yêu cầu đi tiếp. Việc chặn (trả 401) KHÔNG làm ở đây mà do SecurityConfig:
 *    đường nào đòi đăng nhập mà SecurityContext trống thì bị 401.
 *
 * Lưu ý: KHÔNG gắn @Component lên class này. Spring Boot sẽ tự đăng ký nó một lần nữa và bộ lọc chạy hai lần.
 * Ta tạo nó bằng new trong SecurityConfig.
 */
public class JwtAuthFilter extends OncePerRequestFilter {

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
            jwtService.parse(header.substring(BEARER.length()).trim())
                    .filter(principal -> !revocation.isRevoked(principal))   // đã thu hồi thì coi như chưa đăng nhập
                    .ifPresent(principal -> {
                        var auth = new UsernamePasswordAuthenticationToken(
                                principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + principal.role())));
                        SecurityContextHolder.getContext().setAuthentication(auth);
                    });
        }
        chain.doFilter(request, response);
    }
}

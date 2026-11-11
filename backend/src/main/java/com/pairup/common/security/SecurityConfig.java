package com.pairup.common.security;

import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Cấu hình bảo mật: đường nào mở tự do, đường nào cần đăng nhập, cách báo lỗi.
 * Luồng của MỌI yêu cầu vào server: [JwtAuthFilter đọc token (nếu có)] -> [kiểm tra quyền theo bảng bên dưới]
 * -> controller. Nếu cần đăng nhập mà chưa có người dùng hợp lệ thì trả 401.
 */
@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * Dịch vụ tra người dùng theo tên mà hệ thống KHÔNG dùng (đăng nhập bằng email + mật khẩu do AuthService tự làm, phiên bằng JWT). Phải khai báo để Spring
     * Boot không tự tạo một người dùng "user" với mật khẩu NGẪU NHIÊN rồi in mật khẩu đó ra log lúc khởi động ("Using generated security password"):
     * tài khoản đó không dùng được vào đâu nhưng mật khẩu nằm trong log là thói quen xấu. Tra ra gì cũng báo không có.
     */
    @Bean
    public UserDetailsService userDetailsService() {
        return username -> {
            throw new UsernameNotFoundException("Hệ thống không đăng nhập bằng tên người dùng");
        };
    }

    /**
     * CORS cho web admin: trang admin chạy ở địa chỉ KHÁC backend (ví dụ http://localhost:5173 gọi http://localhost:8080), nên trình duyệt chỉ cho gọi nếu
     * backend cho phép đúng địa chỉ đó. Chỉ áp dụng cho /api/admin/** và chỉ cho đúng các địa chỉ khai báo ở {@code pairup.admin.allowed-origins}
     * (ADMIN_ALLOWED_ORIGINS, cách nhau bằng dấu phẩy), kèm cho phép gửi cookie (refresh token). App Android không dùng CORS.
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${pairup.admin.allowed-origins:http://localhost:5173,http://127.0.0.1:5173}") List<String> allowedOrigins) {
        CorsConfiguration admin = new CorsConfiguration();
        admin.setAllowedOrigins(allowedOrigins.stream().map(String::trim).filter(o -> !o.isEmpty()).toList());
        admin.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        admin.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        admin.setAllowCredentials(true);
        admin.setMaxAge(Duration.ofHours(1));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/admin/**", admin);
        return source;
    }

    /**
     * Quy tắc truy cập:
     * - Mở tự do (permitAll): register, login, refresh, actuator/health, Swagger.
     * - Mọi đường khác: phải có access token hợp lệ.
     * - csrf tắt và phiên STATELESS: API dùng token trong header, server không giữ phiên đăng nhập.
     * - Chưa đăng nhập thì trả 401 (mặc định của Spring là 403, dễ gây hiểu nhầm).
     * - JwtAuthFilter được gắn TRƯỚC UsernamePasswordAuthenticationFilter để đọc access token từ header
     *   và xác định người dùng trước khi Spring kiểm tra quyền.
     */
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, JwtService jwtService,
                                           TokenRevocationService revocation) throws Exception {
        http
                // API dùng token trong header nên tắt CSRF. Ngoại lệ DUY NHẤT dùng cookie là refresh token của web admin (/api/admin/auth/refresh và /logout):
                // cookie đó đặt SameSite=Strict nên trình duyệt không gửi kèm yêu cầu xuất phát từ trang khác (xem AdminAuthController).
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())                    // CORS chỉ áp dụng cho /api/admin/** (xem corsConfigurationSource)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // Web admin: ba API xác thực mở tự do (đăng nhập, làm mới bằng cookie, đăng xuất); mọi API admin còn lại chỉ ROLE_ADMIN vào được
                        // (người dùng thường nhận 403, chưa đăng nhập nhận 401).
                        .requestMatchers(HttpMethod.POST, "/api/admin/auth/login", "/api/admin/auth/refresh", "/api/admin/auth/logout").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        // Các API người dùng gọi KHI CHƯA đăng nhập: đăng ký, đăng nhập, làm mới token, xác nhận email,
                        // gửi lại mã, và ba bước quên mật khẩu.
                        .requestMatchers(HttpMethod.POST,
                                "/api/auth/register", "/api/auth/login", "/api/auth/refresh",
                                "/api/auth/verify-email", "/api/auth/resend-verification",
                                "/api/auth/forgot-password", "/api/auth/verify-reset-code",
                                "/api/auth/reset-password").permitAll()
                        .requestMatchers("/actuator/health").permitAll()
                        // WebSocket: bước bắt tay HTTP (GET /ws kèm Upgrade) được mở tự do vì trình duyệt/app không gắn
                        // được header Authorization theo kiểu thường. Việc XÁC THỰC làm ở khung STOMP CONNECT (xem
                        // StompAuthChannelInterceptor): không có token hợp lệ thì bị từ chối ngay tại đó.
                        .requestMatchers("/ws", "/ws/**").permitAll()
                        // Cơ chế báo lỗi của Spring Boot: Khi code của bạn bị nổ lỗi
                        //(ví dụ: NullPointerException do code ngu, lỗi chia cho 0, hoặc lỗi kết nối DB),
                        //hệ thống sẽ ngầm quăng ra lỗi 500 (Internal Server Error).
                        //Lúc này, bên trong nội bộ, Spring tự động "chở" cái lỗi đó chạy đến một
                        //đường dẫn ngầm có tên là /error để render ra kết quả trả về cho Frontend.
                        // Spring Security nhảy vào phá đám: Nếu bạn không có dòng .permitAll() kia,
                        //Spring Security sẽ chặn cái request đi đến /error lại và bảo: "Ê khoan! Mày muốn xem lỗi à?
                        //Token đăng nhập của mày đâu? Chỗ này khóa rồi!".
                        // Hậu quả (Cú lừa ngoạn mục): Vì bị Spring Security chặn, nên thay vì xuất ra lỗi 500
                        //(lỗi logic code), Spring Security lại quăng ra lỗi 401 Unauthorized (lỗi chưa đăng nhập - do cái HttpStatusEntryPoint).
                        // Dev khóc thét: Frontend gọi API, tự nhiên thấy báo 401. Dev backend cắm mặt đi fix lỗi
                        //tạo Token, sửa JWT, sửa chữ ký các kiểu con đà điểu suốt 3 ngày không được.
                        //Trong khi thực ra Token đúng 100%, lỗi thật sự là do... dưới hàm Service bị NullPointerException
                        .requestMatchers("/error").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .anyRequest().authenticated())
                // Bệnh mặc định của Spring: Nếu bạn truy cập vào một API bắt buộc phải đăng nhập (ví dụ /api/users),
                // nhưng bạn không gửi Token, Spring Security mặc định sẽ nghĩ bạn là người dùng web.
                // Nó sẽ trả về mã 302 Redirect để chuyển hướng bạn văng ra trang /login (trang giao diện HTML mặc định của Spring).
                // Thực tế khi làm API: Frontend (React, Mobile) gọi API không cần trang HTML,
                // nó cần một file JSON và một mã lỗi chuẩn (như 401 Unauthorized).
                // Cách giải quyết: Đoạn code dưới bảo với Spring rằng: "Nếu có ai đó chưa đăng nhập mà dám mò
                // vào API, đừng có chuyển hướng đi đâu cả, trả thẳng mã 401 (UNAUTHORIZED)!".
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .addFilterBefore(new JwtAuthFilter(jwtService, revocation), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
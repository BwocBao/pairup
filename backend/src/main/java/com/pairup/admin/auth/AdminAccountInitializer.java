package com.pairup.admin.auth;

import com.pairup.progress.service.LevelHistoryService;
import com.pairup.user.entity.User;
import com.pairup.user.repository.UserRepository;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tạo tài khoản ADMIN từ biến môi trường lúc khởi động (ADMIN_EMAIL, ADMIN_PASSWORD). Tài khoản admin KHÔNG đặt trong migration của Flyway: mật khẩu
 * mà nằm trong mã nguồn thì ai đọc được GitHub cũng biết.
 *
 * Quy tắc, chạy mỗi lần khởi động và lặp lại an toàn:
 *  - Không đặt ADMIN_EMAIL: không làm gì (server chạy bình thường, chỉ không có admin).
 *  - Chưa có tài khoản với email đó: tạo mới (đã xác nhận email, role ADMIN) với mật khẩu cho trước. Mật khẩu phải đủ mạnh như lúc đăng ký (8 đến 72
 *    ký tự, có chữ hoa, chữ thường, chữ số), không thì server KHÔNG khởi động (lỗi cấu hình phải lộ ra ngay).
 *  - Đã có và đã là ADMIN: giữ nguyên mật khẩu hiện tại (đổi biến môi trường không đổi mật khẩu); chỉ đảm bảo tài khoản đang ACTIVE.
 *  - Đã có nhưng là người dùng thường: KHÔNG tự nâng quyền (tránh việc ai đó đăng ký trước bằng email này rồi được làm admin); chỉ ghi cảnh báo, hãy dùng email khác.
 */
@Component
public class AdminAccountInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminAccountInitializer.class);
    private static final Pattern STRONG = Pattern.compile("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).{8,72}$");

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final LevelHistoryService levelHistory;
    private final String email;
    private final String password;

    public AdminAccountInitializer(UserRepository users, PasswordEncoder passwordEncoder, LevelHistoryService levelHistory,
                                   @Value("${pairup.admin.email:}") String email, @Value("${pairup.admin.password:}") String password) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.levelHistory = levelHistory;
        this.email = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        this.password = password == null ? "" : password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        // 1. Không cấu hình admin: bỏ qua (server vẫn chạy)
        if (email.isEmpty()) {
            log.info("[ADMIN] Chưa đặt ADMIN_EMAIL: không tạo tài khoản admin");
            return;
        }
        // 2. Email đã có tài khoản: không tạo thêm, không đổi mật khẩu, không tự nâng quyền (xem quy tắc ở đầu lớp)
        Optional<User> existing = users.findByEmail(email);
        if (existing.isPresent()) {
            User user = existing.get();
            if (!AdminAuthService.ADMIN.equals(user.getRole())) {
                log.warn("[ADMIN] Email {} đã là tài khoản người dùng thường, KHÔNG tự nâng quyền. Hãy đặt ADMIN_EMAIL khác.", email);
            } else if (users.changeStatus(user.getId(), "ACTIVE") == 1) {
                log.warn("[ADMIN] Tài khoản admin {} đang bị khóa, đã mở khóa lại", email);
            }
            return;
        }
        // 3. Chưa có: tạo mới. Mật khẩu yếu thì ném lỗi để server không khởi động (lỗi cấu hình phải lộ ra ngay, không âm thầm tạo admin yếu)
        if (!STRONG.matcher(password).matches()) {
            throw new IllegalStateException("ADMIN_PASSWORD phải dài 8 đến 72 ký tự, có chữ hoa, chữ thường và chữ số");
        }
        User admin = new User();
        admin.setEmail(email);
        admin.setPasswordHash(passwordEncoder.encode(password));
        admin.setDisplayName("Quản trị viên");
        admin.setRole(AdminAuthService.ADMIN);
        admin.setLevel("C2");
        admin.setEmailVerified(true);          // admin không đi qua bước nhập mã email, nên đánh dấu đã xác nhận để đăng nhập được ngay
        User saved = users.save(admin);
        levelHistory.recordInitial(saved);     // ghi dòng "trình độ ban đầu" như mọi tài khoản, để các màn dùng lịch sử trình độ không gặp người thiếu dòng
        log.info("[ADMIN] Đã tạo tài khoản admin {}", email);
    }
}

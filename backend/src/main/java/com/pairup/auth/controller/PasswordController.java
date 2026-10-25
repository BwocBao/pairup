package com.pairup.auth.controller;

import com.pairup.auth.dto.AuthResponse;
import com.pairup.auth.dto.ChangePasswordRequest;
import com.pairup.auth.service.PasswordService;
import com.pairup.common.security.AuthPrincipal;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** API về mật khẩu của chính người đang đăng nhập. Cần đăng nhập (SecurityConfig: anyRequest().authenticated()). */
@RestController
@RequestMapping("/api/users/me/password")
public class PasswordController {

    private final PasswordService passwordService;

    public PasswordController(PasswordService passwordService) {
        this.passwordService = passwordService;
    }

    /**
     * ĐỔI MẬT KHẨU. Luồng (chi tiết ở PasswordService.changePassword):
     * 1. Giới hạn số lần thử theo người dùng, rồi kiểm tra mật khẩu hiện tại. Sai thì 400 INVALID_CURRENT_PASSWORD.
     * 2. Mật khẩu mới phải khác cũ và đủ mạnh (kiểm tra ở ChangePasswordRequest).
     * 3. Lưu mật khẩu mới, ĐĂNG XUẤT MỌI THIẾT BỊ (mọi token cũ, cả access token, bị vô hiệu ngay).
     * 4. Trả 200 và AuthResponse chứa token MỚI cho thiết bị đang dùng. App PHẢI lưu token mới này thay token cũ,
     *    nếu không lần gọi API kế tiếp sẽ bị 401 (token cũ đã bị thu hồi).
     * Lỗi: 400, 401, 429 (thử mật khẩu hiện tại quá nhiều lần).
     */
    @PutMapping
    public AuthResponse changePassword(@AuthenticationPrincipal AuthPrincipal principal,
                                       @Valid @RequestBody ChangePasswordRequest request) {
        return passwordService.changePassword(principal.userId(), request);
    }
}

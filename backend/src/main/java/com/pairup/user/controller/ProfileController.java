package com.pairup.user.controller;

import com.pairup.common.security.AuthPrincipal;
import com.pairup.user.dto.UpdateProfileRequest;
import com.pairup.user.dto.UserResponse;
import com.pairup.user.service.ProfileService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * API xem và sửa hồ sơ của CHÍNH người đang đăng nhập. Cần đăng nhập (SecurityConfig: anyRequest().authenticated()).
 *
 * NGUYÊN TẮC CHUNG của các API "/me": "tôi là ai" luôn lấy từ access token (AuthPrincipal), KHÔNG BAO GIỜ từ
 * dữ liệu client gửi lên. Đó là lý do đường dẫn là "/me" chứ không phải "/users/{id}": không có cách nào truyền
 * id của người khác vào.
 */
@RestController
@RequestMapping("/api/users/me")
public class ProfileController {

    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    /**
     * LẤY HỒ SƠ CỦA CHÍNH MÌNH. Luồng:
     * 1. JwtAuthFilter đọc access token trong header, đặt AuthPrincipal vào SecurityContext.
     *    Không có token hoặc token sai/đã bị thu hồi thì Spring trả 401, không vào tới hàm này.
     * 2. @AuthenticationPrincipal đưa AuthPrincipal vào tham số.
     * 3. Đọc user từ CSDL, đổi sang UserResponse (không có mật khẩu) rồi trả 200.
     */
    @GetMapping
    public UserResponse me(@AuthenticationPrincipal AuthPrincipal principal) {
        return UserResponse.from(profileService.getById(principal.userId()));
    }

    /**
     * SỬA HỒ SƠ. Luồng:
     * 1. Spring đọc JSON thành UpdateProfileRequest và chạy kiểm tra hình thức (@Size...). Sai thì 400.
     * 2. ProfileService.updateProfile chỉ sửa trường nào client có gửi (null = giữ nguyên), kiểm tra mục tiêu và
     *    số phút bằng ProfileRules. KHÔNG có đường nào sửa trình độ.
     * 3. Trả 200 và hồ sơ mới.
     * Lỗi: 400 (dữ liệu sai), 401 (chưa đăng nhập).
     */
    @PutMapping
    public UserResponse updateMe(@AuthenticationPrincipal AuthPrincipal principal,
                                 @Valid @RequestBody UpdateProfileRequest request) {
        return UserResponse.from(profileService.updateProfile(principal.userId(), request));
    }
}

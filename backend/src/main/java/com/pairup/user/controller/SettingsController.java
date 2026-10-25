package com.pairup.user.controller;

import com.pairup.common.security.AuthPrincipal;
import com.pairup.user.dto.SettingsResponse;
import com.pairup.user.dto.UpdateSettingsRequest;
import com.pairup.user.service.SettingsService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** API cài đặt của chính người dùng (nhắc luyện tập, giọng gia sư AI, quyền riêng tư, thông báo). Cần đăng nhập. */
@RestController
@RequestMapping("/api/users/me/settings")
public class SettingsController {

    private final SettingsService settingsService;

    public SettingsController(SettingsService settingsService) {
        this.settingsService = settingsService;
    }

    /**
     * LẤY CÀI ĐẶT. Luồng: lấy cài đặt của người dùng theo id từ token; nếu chưa có thì tạo bộ mặc định
     * rồi trả luôn, nên app không bao giờ gặp "chưa có cài đặt".
     */
    @GetMapping
    public SettingsResponse settings(@AuthenticationPrincipal AuthPrincipal principal) {
        return SettingsResponse.from(settingsService.get(principal.userId()));
    }

    /**
     * SỬA CÀI ĐẶT (từng phần). Luồng: client chỉ gửi những trường muốn đổi; SettingsService kiểm tra (tốc độ AI
     * chỉ 0.75/1.00/1.25, ngày nhắc 0..127) rồi ghi đè; trả cài đặt đầy đủ sau khi sửa.
     * Lỗi: 400 (giá trị sai), 401.
     */
    @PutMapping
    public SettingsResponse updateSettings(@AuthenticationPrincipal AuthPrincipal principal,
                                           @Valid @RequestBody UpdateSettingsRequest request) {
        return SettingsResponse.from(settingsService.update(principal.userId(), request));
    }
}

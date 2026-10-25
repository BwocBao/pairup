package com.pairup.user.controller;

import com.pairup.common.security.AuthPrincipal;
import com.pairup.user.dto.UpdateProfileRequest;
import com.pairup.user.dto.UserResponse;
import com.pairup.user.service.ProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "4. Hồ sơ",
        description = "Xem và sửa hồ sơ của chính người đang đăng nhập. Đường dẫn là /me, server luôn lấy danh tính từ token, không nhận id từ app.")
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
    @Operation(summary = "Xem hồ sơ của mình", description = """
            **Khi nào gọi:** khi mở app (đã có token) hoặc vào màn Hồ sơ, để lấy dữ liệu mới nhất. Cần `Authorization: Bearer`.

            **Nhận:** `id`, `email`, `displayName`, `level` (trình độ hiện tại), `goals`, `dailyGoalMinutes`, `avatarUrl`.
            `avatarUrl` là `null` nếu chưa có ảnh, lúc đó app hiện ảnh mặc định; có thì tải ảnh trực tiếp từ đường dẫn đó.

            **Mẹo:** nếu gọi lúc khởi động mà nhận 401, thử làm mới token một lần (`POST /api/auth/refresh`) trước khi đưa về Đăng nhập.
            """)
    @ApiResponse(responseCode = "200", description = "Hồ sơ của người đang đăng nhập.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập, token hết hạn hoặc đã bị thu hồi. Thử làm mới token.")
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
    @Operation(summary = "Sửa hồ sơ (sửa từng phần)", description = """
            **Khi nào gọi:** nút Sửa ở thẻ Mục tiêu hôm nay và màn sửa hồ sơ. Cần `Authorization: Bearer`.

            **Gửi:** chỉ những trường muốn đổi. Trường nào không gửi thì giữ nguyên.
            - `displayName`: 1 đến 50 ký tự (khoảng trắng hai đầu được cắt bỏ).
            - `goals`: chọn trong `DAILY`, `TRAVEL`, `WORK`, `EXAM`, `FUN`. Gửi `[]` là xóa hết mục tiêu.
            - `dailyGoalMinutes`: chỉ nhận `5`, `10`, `15`, `30`.

            **Không sửa được qua API này:** `level` (trình độ do hệ thống tự nâng), email, mật khẩu (dùng API riêng), ảnh đại diện
            (dùng API ảnh). Gửi thêm trường lạ thì bị bỏ qua, không báo lỗi.

            **Nhận:** hồ sơ đầy đủ sau khi sửa, app cập nhật giao diện theo kết quả này.
            """)
    @ApiResponse(responseCode = "200", description = "Hồ sơ sau khi sửa.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: tên rỗng hoặc quá dài, mục tiêu hoặc số phút không hợp lệ.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @PutMapping
    public UserResponse updateMe(@AuthenticationPrincipal AuthPrincipal principal,
                                 @Valid @RequestBody UpdateProfileRequest request) {
        return UserResponse.from(profileService.updateProfile(principal.userId(), request));
    }
}

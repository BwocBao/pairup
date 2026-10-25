package com.pairup.auth.controller;

import com.pairup.auth.dto.AuthResponse;
import com.pairup.auth.dto.ChangePasswordRequest;
import com.pairup.auth.service.PasswordService;
import com.pairup.common.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** API về mật khẩu của chính người đang đăng nhập. Cần đăng nhập (SecurityConfig: anyRequest().authenticated()). */
@Tag(name = "6. Mật khẩu và thiết bị",
        description = "Đổi mật khẩu khi đang đăng nhập, xem và đăng xuất từng thiết bị đang đăng nhập.")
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
    @Operation(summary = "Đổi mật khẩu", description = """
            **Khi nào gọi:** màn Đổi mật khẩu (người dùng đang đăng nhập). Cần `Authorization: Bearer`.

            **Gửi:** `currentPassword` (mật khẩu hiện tại), `newPassword` (8 đến 72 ký tự, có chữ hoa, chữ thường, chữ số, và phải khác
            mật khẩu cũ). Tùy chọn `deviceName`.

            **Nhận:** `AuthResponse` với **token MỚI** cho thiết bị đang dùng.

            **Rất quan trọng:** đổi mật khẩu **đăng xuất mọi thiết bị**, kể cả token đang dùng. App **phải lưu ngay token mới** thay token cũ,
            nếu không lần gọi API kế tiếp sẽ bị 401. Các thiết bị khác của người này sẽ phải đăng nhập lại.

            **Giới hạn:** tối đa 5 lần nhập sai mật khẩu hiện tại mỗi 15 phút (chống đoán mật khẩu).
            """)
    @ApiResponse(responseCode = "200", description = "Đã đổi mật khẩu. Trả token mới, phải thay token cũ.")
    @ApiResponse(responseCode = "400", description = "`INVALID_CURRENT_PASSWORD` (sai mật khẩu hiện tại) hoặc `VALIDATION_ERROR` (mật khẩu mới yếu hoặc trùng mật khẩu cũ).")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`: nhập sai mật khẩu hiện tại quá 5 lần trong 15 phút.")
    @PutMapping
    public AuthResponse changePassword(@AuthenticationPrincipal AuthPrincipal principal,
                                       @Valid @RequestBody ChangePasswordRequest request) {
        return passwordService.changePassword(principal.userId(), request);
    }
}

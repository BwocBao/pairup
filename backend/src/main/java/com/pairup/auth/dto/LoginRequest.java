package com.pairup.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Dữ liệu client gửi lên khi ĐĂNG NHẬP.
 * Ở đăng nhập ta CHỈ kiểm tra không rỗng và không quá dài, KHÔNG kiểm tra độ mạnh mật khẩu: nếu kiểm tra
 * thì kẻ xấu biết được "mật khẩu này không thể là mật khẩu của ai" và thu hẹp phạm vi đoán; ngoài ra
 * tài khoản cũ có thể được tạo từ trước khi có quy tắc.
 * Giới hạn độ dài (255, 200) để chặn kẻ gửi chuỗi khổng lồ làm tốn bộ nhớ khi băm.
 */
public record LoginRequest(
        @Schema(description = "Email đã đăng ký.", example = "an.nguyen@gmail.com")
        @NotBlank @Size(max = 255) String email,
        @Schema(description = "Mật khẩu.", example = "Abcd1234")
        @NotBlank @Size(max = 200) String password,
        // Tên thiết bị do app tự gửi (ví dụ "Oppo Reno 15") để hiện trong màn "Thiết bị đăng nhập". Tùy chọn.
        @Schema(description = "Tên thiết bị (tùy chọn), hiện ở màn Thiết bị đăng nhập.", example = "Oppo Reno 15")
        @Size(max = 100) String deviceName) {
}

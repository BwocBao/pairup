package com.pairup.auth.dto;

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
        @NotBlank @Size(max = 255) String email,
        @NotBlank @Size(max = 200) String password,
        // Tên thiết bị do app tự gửi (ví dụ "Oppo Reno 15") để hiện trong màn "Thiết bị đăng nhập". Tùy chọn.
        @Size(max = 100) String deviceName) {
}

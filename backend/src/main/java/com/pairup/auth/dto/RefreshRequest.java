package com.pairup.auth.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Dữ liệu client gửi lên khi LÀM MỚI TOKEN: chuỗi refresh token GỐC mà server đã trả cho app
 * (ở lần đăng nhập hoặc lần làm mới trước). Server băm chuỗi này rồi mới tìm trong CSDL.
 */
public record RefreshRequest(@NotBlank String refreshToken) {
}

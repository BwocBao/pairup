package com.pairup.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import com.pairup.user.dto.UserResponse;

/**
 * Kết quả trả về khi ĐĂNG NHẬP hoặc LÀM MỚI TOKEN.
 * - accessToken : JWT ngắn hạn (15 phút), app gửi trong header "Authorization: Bearer <accessToken>" mỗi lần gọi API.
 * - expiresIn   : số giây sống của accessToken (900), để app biết khi nào cần làm mới.
 * - refreshToken: chuỗi dài hạn (30 ngày), CHỈ dùng để đổi lấy cặp token mới. App phải cất an toàn, và sau mỗi
 *                 lần làm mới phải thay bằng refreshToken MỚI (cái cũ đã bị đánh dấu đã dùng).
 * - user        : thông tin người dùng (không có mật khẩu) để app hiện ngay, khỏi gọi thêm /users/me.
 */
public record AuthResponse(
        @Schema(description = "Token ngắn hạn (15 phút). Gửi trong header Authorization: Bearer <accessToken> ở mọi API có ổ khóa.")
        String accessToken,
        @Schema(description = "Số giây accessToken còn sống (900).", example = "900")
        long expiresIn,
        @Schema(description = "Token dài hạn (30 ngày), chỉ dùng để đổi lấy cặp token mới ở POST /api/auth/refresh. Cất an toàn, và sau mỗi lần làm mới phải thay bằng token mới.")
        String refreshToken,
        @Schema(description = "Hồ sơ người dùng, để hiện ngay mà khỏi gọi thêm GET /api/users/me.")
        UserResponse user) {
}

package com.pairup.admin.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Kết quả đăng nhập hoặc làm mới của web admin. Refresh token KHÔNG nằm trong nội dung này: nó nằm trong cookie HttpOnly. */
public record AdminSessionResponse(
        @Schema(description = "Token ngắn hạn (15 phút). Web admin giữ trong BỘ NHỚ (không lưu localStorage) và gửi trong header "
                + "`Authorization: Bearer <accessToken>` ở mọi API `/api/admin/**`.")
        String accessToken,
        @Schema(description = "Số giây `accessToken` còn sống (900). Hết hạn thì gọi `POST /api/admin/auth/refresh`.", example = "900")
        long expiresIn,
        @Schema(description = "Quản trị viên vừa đăng nhập.")
        AdminProfileResponse admin) {
}

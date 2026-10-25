package com.pairup.common.security;

import java.time.Instant;
import java.util.UUID;

/**
 * "Người đang gọi API", rút ra từ access token (JwtService.parse tạo ra, JwtAuthFilter đặt vào SecurityContext).
 * Controller nhận nó bằng @AuthenticationPrincipal. Mọi thông tin ở đây đến từ TOKEN đã được kiểm tra chữ ký,
 * không bao giờ lấy từ dữ liệu client gửi lên.
 *
 * - userId     : id người dùng (claim "sub").
 * - role       : "USER" hoặc "ADMIN".
 * - familyId   : họ refresh token = thiết bị đang dùng (claim "fid"). Dùng để đăng xuất đúng thiết bị này.
 * - jti        : mã duy nhất của token (dự phòng để thu hồi từng token riêng lẻ).
 * - issuedAtMs : thời điểm cấp token, mili giây (claim "ts"). So với mốc "thu hồi trước thời điểm X" trong Redis.
 * - expiresAt  : hạn của token.
 */
public record AuthPrincipal(Long userId, String role, UUID familyId, String jti,
                            long issuedAtMs, Instant expiresAt) {
}

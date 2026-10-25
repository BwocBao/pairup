package com.pairup.auth.service;

import com.pairup.auth.dto.AuthResponse;
import com.pairup.common.security.JwtService;
import com.pairup.user.dto.UserResponse;
import com.pairup.user.entity.User;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Mở một PHIÊN ĐĂNG NHẬP mới cho một người (một thiết bị): tạo "họ" mới, cấp refresh token đầu tiên của họ,
 * cấp access token. Dùng chung cho mọi chỗ cần "đăng nhập thành công": đăng nhập, xác nhận email (đăng nhập luôn),
 * đổi mật khẩu (cấp phiên mới cho thiết bị đang dùng). Gom về một chỗ để cách cấp token không bao giờ lệch nhau.
 */
@Service
public class SessionIssuer {

    private final RefreshTokenService refreshTokens;
    private final JwtService jwtService;

    public SessionIssuer(RefreshTokenService refreshTokens, JwtService jwtService) {
        this.refreshTokens = refreshTokens;
        this.jwtService = jwtService;
    }

    /**
     * Họ (familyId) gắn access token với refresh token của lần đăng nhập này, để sau này đăng xuất đúng thiết
     * bị này mà không ảnh hưởng thiết bị khác. deviceName có thể rỗng.
     */
    public AuthResponse start(User user, String deviceName) {
        UUID familyId = UUID.randomUUID();
        String refreshToken = refreshTokens.issue(user.getId(), familyId, deviceName);
        return new AuthResponse(jwtService.generateAccessToken(user, familyId),
                jwtService.accessTtlSeconds(), refreshToken, UserResponse.from(user));
    }
}

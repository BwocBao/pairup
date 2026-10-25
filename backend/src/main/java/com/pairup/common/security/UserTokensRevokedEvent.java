package com.pairup.common.security;

/**
 * Sự kiện: mọi token của MỘT NGƯỜI cấp TRƯỚC thời điểm {@code issuedBeforeMs} (mili giây) vừa bị thu hồi (đăng xuất mọi
 * thiết bị, đổi mật khẩu, đặt lại mật khẩu, sau này cả khóa tài khoản). Cùng quy tắc "nhỏ hơn hẳn" với
 * TokenRevocationService.isRevoked: kết nối mở bằng token cấp đúng thời điểm này hoặc sau đó thì KHÔNG bị đóng
 * (đó là token mới của chính phiên vừa được cấp).
 */
public record UserTokensRevokedEvent(Long userId, long issuedBeforeMs) {
}

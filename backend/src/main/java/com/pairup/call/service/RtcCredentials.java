package com.pairup.call.service;

import java.time.Instant;

/**
 * Đủ thông tin để một máy vào phòng gọi trên SDK: App ID, tên phòng, mã người dùng trong phòng (uid), token do server ký và lúc token hết hạn.
 * {@code token} rỗng nghĩa là server chưa cấu hình App Certificate (chỉ dùng khi thử, xem AgoraRtcTokenProvider).
 */
public record RtcCredentials(String appId, String channel, int uid, String token, Instant expiresAt) {
}

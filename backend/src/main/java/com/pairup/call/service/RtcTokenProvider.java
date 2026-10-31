package com.pairup.call.service;

/**
 * Ký token cho một người vào phòng gọi của SDK. Là interface để CallService không biết SDK nào đứng sau (hiện là Agora, xem
 * AgoraRtcTokenProvider); đổi SDK chỉ cần viết cài đặt mới.
 *
 * Server CHỈ KÝ token. Hình và tiếng đi thẳng giữa hai máy qua máy chủ của SDK, không qua server của PairUp.
 */
public interface RtcTokenProvider {

    /** Đã đủ cấu hình để ký chưa. Chưa thì không cho bắt đầu cuộc gọi (báo lỗi ngay, không để đổ chuông rồi mới hỏng). */
    boolean isConfigured();

    /** Ký token cho người dùng {@code userId} vào phòng {@code channel}, sống theo pairup.call.token-ttl. */
    RtcCredentials issue(String channel, long userId);
}

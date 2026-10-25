package com.pairup.realtime.dto;

import java.time.Instant;

/**
 * Trả lời của server cho /app/ping, đến kênh riêng /user/queue/pong.
 * - userId    : người server nhận ra từ token lúc CONNECT (để app chắc chắn kết nối đang dùng đúng tài khoản).
 * - serverTime: giờ server (UTC, ISO-8601).
 * - echo      : chuỗi app đã gửi, trả lại nguyên văn (null nếu app không gửi).
 */
public record PongMessage(Long userId, Instant serverTime, String echo) {
}

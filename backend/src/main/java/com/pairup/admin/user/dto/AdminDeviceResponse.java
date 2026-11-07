package com.pairup.admin.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/** Một thiết bị (phiên đăng nhập) của người dùng, dành cho admin điều tra. */
public record AdminDeviceResponse(
        @Schema(description = "Định danh thiết bị (họ refresh token).", example = "3f2a9c1e-4b7d-4e0f-8a1b-2c3d4e5f6a7b")
        UUID familyId,
        @Schema(description = "Tên máy app gửi lúc đăng nhập; null nếu không có.", nullable = true, example = "Oppo Reno 15")
        String deviceName,
        @Schema(description = "User-Agent của yêu cầu đăng nhập (rút gọn); null với phiên tạo trước khi có tính năng này.", nullable = true,
                example = "okhttp/4.12.0")
        String deviceInfo,
        @Schema(description = "Địa chỉ IP lúc đăng nhập; null với phiên cũ.", nullable = true, example = "113.161.20.8")
        String ip,
        @Schema(description = "Lần làm mới token gần nhất của thiết bị, xấp xỉ hoạt động lần cuối (chính xác cỡ 15 phút).", example = "2026-11-06T14:00:00Z")
        Instant lastActiveAt,
        @Schema(description = "Phiên còn dùng được (chưa đăng xuất, chưa hết hạn).", example = "true")
        boolean active) {
}

package com.pairup.admin.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** Một người dùng trong danh sách của admin. */
public record AdminUserSummaryResponse(
        @Schema(description = "Mã người dùng.", example = "42")
        Long id,
        @Schema(description = "Email (chữ thường).", example = "an.nguyen@gmail.com")
        String email,
        @Schema(description = "Tên hiển thị.", example = "Nguyễn An")
        String displayName,
        @Schema(description = "Đường dẫn ảnh đại diện; null nếu chưa có.", nullable = true, example = "https://res.cloudinary.com/demo/avatars/42.jpg")
        String avatarUrl,
        @Schema(description = "Trình độ hiện tại (A1 đến C2).", example = "B1")
        String level,
        @Schema(description = "Vai trò: `USER` hoặc `ADMIN`.", allowableValues = {"USER", "ADMIN"}, example = "USER")
        String role,
        @Schema(description = "Trạng thái: `ACTIVE` hoặc `BANNED` (bị khóa, không đăng nhập được).", allowableValues = {"ACTIVE", "BANNED"}, example = "ACTIVE")
        String status,
        @Schema(description = "Đã xác nhận email chưa.", example = "true")
        boolean emailVerified,
        @Schema(description = "Lúc tạo tài khoản (UTC).", example = "2026-10-20T08:15:00Z")
        Instant createdAt,
        @Schema(description = "Lần đăng nhập thành công gần nhất (UTC); null nếu chưa đăng nhập lần nào.", nullable = true, example = "2026-11-06T14:00:00Z")
        Instant lastLoginAt) {
}

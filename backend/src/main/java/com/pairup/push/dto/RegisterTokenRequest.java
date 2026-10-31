package com.pairup.push.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Dữ liệu app gửi khi đăng ký hoặc xóa mã thiết bị FCM của máy này. */
public record RegisterTokenRequest(
        @Schema(description = "Mã thiết bị do Firebase cấp cho máy này (FirebaseMessaging.getInstance().getToken()). Tối đa 255 ký tự.",
                example = "dQw4w9WgXcQ:APA91bHun4MxP5egoKMwt2KZFBaFUH-1RYqx")
        @NotBlank @Size(max = 255) String fcmToken) {
}

package com.pairup.push.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Mã thiết bị FCM của một máy (bảng device_token, V9__call.sql). Một người có thể có nhiều máy; một mã chỉ thuộc về một người
 * (đăng nhập tài khoản khác trên cùng máy thì mã chuyển sang người mới). Chỉ ĐỌC từ Java, ghi bằng SQL trong DeviceTokenRepository.
 */
@Entity
@Table(name = "device_token")
@Getter
@NoArgsConstructor
public class DeviceToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "fcm_token", nullable = false)
    private String fcmToken;

    @Column(nullable = false)
    private String platform;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}

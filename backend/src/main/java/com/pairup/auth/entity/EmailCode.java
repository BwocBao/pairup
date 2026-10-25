package com.pairup.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Một mã 6 số đã gửi qua email (bảng email_code, tạo bởi V4__email_verification.sql).
 * Dùng cho hai mục đích (Purpose): xác nhận email lúc đăng ký, và quên mật khẩu.
 *
 * Vòng đời một mã:
 *   còn dùng : used_at = null, chưa hết hạn, số lần sai chưa chạm ngưỡng
 *   đã dùng  : nhập đúng (used_at có giá trị)
 *   bị hủy   : nhập sai quá số lần cho phép, hoặc có mã mới được cấp thay (used_at cũng có giá trị)
 * Với mục đích quên mật khẩu, sau khi nhập đúng mã dòng này giữ thêm băm của "resetToken" để bước đặt mật khẩu
 * mới dùng; resetToken dùng một lần (băm bị xóa sau khi dùng).
 */
@Entity
@Table(name = "email_code")
@Getter
@Setter
@NoArgsConstructor
public class EmailCode {

    /** Mục đích của mã. Lưu trong CSDL dạng chữ (EnumType.STRING), khớp ràng buộc CHECK trong V4. */
    public enum Purpose {
        VERIFY_EMAIL, RESET_PASSWORD
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Purpose purpose;

    /**
     * HMAC-SHA256 (64 ký tự hex) của mã. KHÔNG lưu mã gốc. Dùng HMAC với khóa bí mật của server thay vì SHA-256
     * thường vì mã chỉ có 1 triệu khả năng: ai lấy được CSDL sẽ dò hết trong tích tắc nếu không cần khóa.
     */
    @Column(name = "code_hash", nullable = false, columnDefinition = "char(64)")
    private String codeHash;

    /** Số lần nhập sai. Chạm ngưỡng (mặc định 5) thì mã bị hủy. */
    @Column(nullable = false)
    private int attempts = 0;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    /** SHA-256 của resetToken (chỉ RESET_PASSWORD). Rỗng khi chưa cấp hoặc đã dùng. */
    @Column(name = "reset_token_hash", columnDefinition = "char(64)")
    private String resetTokenHash;

    @Column(name = "reset_token_expires_at")
    private Instant resetTokenExpiresAt;
}

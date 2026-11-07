package com.pairup.auth.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Một dòng của bảng "refresh_token" (tạo bởi V2__create_refresh_token.sql). Mỗi dòng là MỘT refresh token
 * đã cấp. Xem RefreshTokenService để biết cách các token xoay vòng và bị thu hồi.
 *
 * Vòng đời một dòng:
 *   còn dùng  : used_at = null, revoked_at = null, chưa hết hạn
 *   đã dùng   : used_at có giá trị; replaced_by trỏ tới token đã thay nó
 *   đã thu hồi: revoked_at có giá trị (đăng xuất, bị khóa, hoặc phát hiện bị dùng lại)
 *
 * Các chỉ mục (trong V2): UNIQUE theo token_hash để tìm nhanh theo bản băm; chỉ mục theo user_id và family_id
 * để thu hồi nhanh cả người hoặc cả thiết bị.
 */
@Entity
@Table(name = "refresh_token")
@Getter
@Setter
@NoArgsConstructor
public class RefreshToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Chủ của token. Chỉ lưu id (không dùng quan hệ @ManyToOne) cho đơn giản. Xóa user thì token tự xóa theo (CASCADE). */
    @Column(name = "user_id", nullable = false)
    private Long userId;

    /**
     * SHA-256 (64 ký tự hex) của chuỗi token gốc. KHÔNG lưu chuỗi gốc: nếu CSDL bị lộ thì kẻ xấu cũng không có
     * token dùng được. columnDefinition="char(64)" khớp kiểu cột trong V2.
     */
    @Column(name = "token_hash", nullable = false, columnDefinition = "char(64)")
    private String tokenHash;

    /**
     * "Họ" của token = một thiết bị. Tạo mới mỗi lần ĐĂNG NHẬP, các token xoay vòng cùng một họ.
     * Thu hồi cả họ = đăng xuất thiết bị đó.
     */
    @Column(name = "family_id", nullable = false)
    private UUID familyId;

    /** Tên thiết bị app gửi lên lúc đăng nhập (để sau này hiện "Thiết bị đăng nhập"). Có thể rỗng. */
    @Column(name = "device_name")
    private String deviceName;

    /** User-Agent của yêu cầu đăng nhập (rút gọn 255 ký tự) và địa chỉ IP lúc đó. Chỉ admin xem (V14); các token xoay vòng cùng họ giữ nguyên hai giá trị này. */
    @Column(name = "device_info")
    private String deviceInfo;

    @Column(name = "ip")
    private String ip;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    /** Hết hạn (mặc định 30 ngày kể từ lúc cấp). Hết hạn thì không làm mới được nữa. */
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    /** Lúc token này được dùng để làm mới. Khác rỗng nghĩa là đã được thay bằng token mới. */
    @Column(name = "used_at")
    private Instant usedAt;

    /** Lúc bị thu hồi. Khác rỗng thì token vô dụng. */
    @Column(name = "revoked_at")
    private Instant revokedAt;

    /** Id của token mới đã thay token này (tạo thành chuỗi A -> B -> C để theo dõi khi điều tra). */
    @Column(name = "replaced_by")
    private Long replacedBy;
}

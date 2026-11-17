package com.pairup.notification.entity;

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
 * Một thông báo của một người (bảng notification, V8__notification.sql). Chỉ ĐỌC từ Java: dòng được tạo và đóng bằng các câu SQL riêng trong
 * NotificationRepository. Hiện kết bạn (lời mời, đã là bạn, bị từ chối) và gọi video (cuộc gọi lỡ) ghi vào đây; cột payload chưa dùng nên chưa ánh xạ.
 * NotificationService đọc ra cho màn Thông báo.
 */
@Entity
@Table(name = "notification")
@Getter
@NoArgsConstructor
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Người NHẬN thông báo. */
    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** FRIEND_REQUEST, FRIEND_ACCEPTED, FRIEND_DECLINED, MISSED_CALL, LEVEL_UP. */
    @Column(nullable = false)
    private String type;

    /** Người gây ra thông báo (người gửi lời mời, người từ chối...). Về null nếu người đó xóa tài khoản. */
    @Column(name = "actor_id")
    private Long actorId;

    @Column(name = "conversation_id")
    private Long conversationId;

    /** Dữ liệu phụ dạng chữ JSON (cột jsonb, chỉ đọc), ví dụ LEVEL_UP: {"from_level":"B1","to_level":"B2"}. null với các loại không có. */
    @Column(name = "payload", insertable = false, updatable = false)
    @org.hibernate.annotations.ColumnTransformer(read = "CAST(payload AS text)")
    private String payload;

    /** Đã xử lý: lời mời đã được trả lời hoặc hai người đã thành bạn; app ẩn nút Chấp nhận / Từ chối. */
    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "read_at")
    private Instant readAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}

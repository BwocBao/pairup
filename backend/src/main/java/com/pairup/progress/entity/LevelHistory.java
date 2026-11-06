package com.pairup.progress.entity;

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
 * Một bước trong hành trình trình độ của người dùng (bảng level_history, V13). Chỉ thêm dòng, không sửa hay xóa:
 * dòng INITIAL ghi lúc đăng ký (from_level rỗng), dòng AUTO ghi mỗi lần hệ thống tự nâng trình độ (làm cùng gia sư AI).
 */
@Entity
@Table(name = "level_history")
@Getter
@NoArgsConstructor
public class LevelHistory {

    public static final String INITIAL = "INITIAL";
    public static final String AUTO = "AUTO";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** Trình độ trước bước này; null ở dòng INITIAL. */
    @Column(name = "from_level")
    private String fromLevel;

    @Column(name = "to_level", nullable = false)
    private String toLevel;

    /** INITIAL hoặc AUTO. */
    @Column(nullable = false)
    private String reason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public LevelHistory(Long userId, String fromLevel, String toLevel, String reason, Instant createdAt) {
        this.userId = userId;
        this.fromLevel = fromLevel;
        this.toLevel = toLevel;
        this.reason = reason;
        this.createdAt = createdAt;
    }
}

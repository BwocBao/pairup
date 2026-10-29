package com.pairup.progress.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Một buổi luyện đã kết thúc của một người (bảng practice_log, V7__daily_goal.sql). Chỉ đọc từ Java: PracticeService ghi bằng
 * câu INSERT riêng (kiểu "thêm nếu chưa có") để ghi lại cùng một buổi hai lần không tạo dòng thứ hai.
 * kind = AI: có topic, không có peerId. kind = HUMAN: có peerId (có thể về null nếu người kia xóa tài khoản), không có topic.
 */
@Entity
@Table(name = "practice_log")
@Getter
@NoArgsConstructor
public class PracticeLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** Ngày (giờ Việt Nam) của buổi luyện, tính theo lúc KẾT THÚC buổi. */
    @Column(name = "activity_date", nullable = false)
    private LocalDate activityDate;

    @Column(nullable = false)
    private String kind;

    private String topic;

    @Column(name = "peer_id")
    private Long peerId;

    @Column(name = "duration_seconds", nullable = false)
    private int durationSeconds;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "ended_at", nullable = false)
    private Instant endedAt;

    @Column(name = "source_ref", nullable = false)
    private String sourceRef;
}

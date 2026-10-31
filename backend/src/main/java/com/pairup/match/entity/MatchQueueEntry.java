package com.pairup.match.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Một người đang chờ ghép (bảng match_queue, V10__match.sql). Mỗi người đúng một dòng; xóa khi ghép xong hoặc hủy tìm.
 * Bộ lọc (trình độ, chủ đề) được CHỤP lúc vào hàng đợi. Chỉ ĐỌC từ Java: dòng được tạo và xóa bằng SQL trong MatchQueueRepository.
 */
@Entity
@Table(name = "match_queue")
@Getter
@NoArgsConstructor
public class MatchQueueEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** 1 = bậc A, 2 = bậc B, 3 = bậc C. */
    @Column(name = "level_group", nullable = false)
    private int levelGroup;

    @Column(name = "match_same", nullable = false)
    private boolean matchSame;

    @Column(name = "match_lower", nullable = false)
    private boolean matchLower;

    @Column(name = "match_higher", nullable = false)
    private boolean matchHigher;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private List<String> topics = new ArrayList<>();

    @Column(name = "enqueued_at", nullable = false)
    private Instant enqueuedAt;
}

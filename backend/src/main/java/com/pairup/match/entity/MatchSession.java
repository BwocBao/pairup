package com.pairup.match.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Một buổi luyện giữa hai người lạ được ghép ngẫu nhiên (bảng match_session). ACTIVE = đang nói chuyện, ENDED = đã kết thúc.
 * Chỉ ĐỌC từ Java: tạo và kết thúc bằng SQL có điều kiện trong MatchSessionRepository (đúng một bên "thắng" khi nhiều việc xảy ra cùng lúc).
 */
@Entity
@Table(name = "match_session")
@Getter
@NoArgsConstructor
public class MatchSession {

    public static final String ACTIVE = "ACTIVE";
    public static final String ENDED = "ENDED";

    @Id
    private UUID id;

    @Column(name = "user_a_id", nullable = false)
    private Long userAId;

    @Column(name = "user_b_id", nullable = false)
    private Long userBId;

    /** "nhỏ:lớn" theo mã người dùng: để biết hai người đã từng ghép với nhau chưa. */
    @Column(name = "pair_key", nullable = false)
    private String pairKey;

    /** Chủ đề trùng của hai người; null nếu không có. */
    private String topic;

    @Column(nullable = false)
    private String status;

    /** END, NEXT, DISCONNECT hoặc BANNED; null khi còn ACTIVE. */
    @Column(name = "end_reason")
    private String endReason;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    public boolean isParticipant(Long userId) {
        return userId != null && (userId.equals(userAId) || userId.equals(userBId));
    }

    /** Người còn lại (không phải {@code me}). Chỉ gọi khi {@code me} thuộc buổi này. */
    public Long peerOf(Long me) {
        return me.equals(userAId) ? userBId : userAId;
    }

    public boolean isActive() {
        return ACTIVE.equals(status);
    }
}

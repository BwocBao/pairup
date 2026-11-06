package com.pairup.feedback.entity;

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

/** Một góp ý hoặc báo lỗi của người dùng (bảng app_feedback, V13). Chỉ thêm dòng; quản trị viên đọc ở web admin (làm sau). */
@Entity
@Table(name = "app_feedback")
@Getter
@NoArgsConstructor
public class AppFeedback {

    public static final String SUGGESTION = "SUGGESTION";
    public static final String BUG = "BUG";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** SUGGESTION (góp ý) hoặc BUG (báo lỗi). */
    @Column(nullable = false)
    private String type;

    /** Khu vực lỗi người dùng chọn (nhiều giá trị): LOGIN, MATCHING, AI_TUTOR, CALL, NOTIFICATION. Cột text[], xem User.goals về cách ánh xạ. */
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private List<String> areas = new ArrayList<>();

    /** Số sao hài lòng 1 đến 5; null nếu không gửi. */
    private Short rating;

    @Column(nullable = false)
    private String content;

    @Column(name = "screenshot_url")
    private String screenshotUrl;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public AppFeedback(Long userId, String type, List<String> areas, Short rating, String content) {
        this.userId = userId;
        this.type = type;
        this.areas = new ArrayList<>(areas);
        this.rating = rating;
        this.content = content;
    }
}

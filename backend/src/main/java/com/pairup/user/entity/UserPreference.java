package com.pairup.user.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Cài đặt của một người dùng (bảng user_preference, tạo bởi V3__create_user_preference.sql). Mỗi người một dòng.
 * Giá trị khởi tạo ở các trường TRÙNG với giá trị DEFAULT trong file SQL; khi tạo dòng mới bằng
 * new UserPreference(userId), người dùng nhận đúng bộ mặc định.
 */
@Entity
@Table(name = "user_preference")
@Getter
@Setter
@NoArgsConstructor
public class UserPreference {

    /** Khóa chính chính là id người dùng (quan hệ một-một với users), nên không dùng @GeneratedValue. */
    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "reminder_enabled", nullable = false)
    private boolean reminderEnabled = false;

    /** LocalTime = giờ trong ngày, không kèm ngày hay múi giờ (giờ nhắc theo đồng hồ của người dùng). */
    @Column(name = "reminder_time")
    private LocalTime reminderTime;

    /** 7 ngày trong tuần dạng bit: bit0 = T2, bit1 = T3, ... bit6 = CN. 127 (nhị phân 1111111) = mọi ngày. */
    @Column(name = "reminder_days", nullable = false)
    private int reminderDays = 127;

    /** Tốc độ gia sư nói: 0.75 (chậm), 1.00 (bình thường), 1.25 (nhanh). BigDecimal để không sai số thập phân. */
    @Column(name = "ai_speed", nullable = false, precision = 3, scale = 2)
    private BigDecimal aiSpeed = new BigDecimal("1.00");

    @Column(name = "ai_show_subtitle", nullable = false)
    private boolean aiShowSubtitle = true;

    @Column(name = "ai_show_translation", nullable = false)
    private boolean aiShowTranslation = false;

    @Column(name = "show_online", nullable = false)
    private boolean showOnline = true;

    @Column(name = "allow_invites", nullable = false)
    private boolean allowInvites = true;

    @Column(name = "ai_memory_enabled", nullable = false)
    private boolean aiMemoryEnabled = true;

    @Column(name = "push_enabled", nullable = false)
    private boolean pushEnabled = true;

    // ---- Bộ lọc ghép cặp (V10__match.sql). Mặc định: chỉ ghép cùng bậc, chủ đề nào cũng được.

    /** Chấp nhận người CÙNG bậc (bậc = nhóm A, B, C). Ít nhất một trong ba cờ ghép phải bật (CSDL có ràng buộc CHECK). */
    @Column(name = "match_same", nullable = false)
    private boolean matchSame = true;

    /** Chấp nhận người ở bậc THẤP hơn. */
    @Column(name = "match_lower", nullable = false)
    private boolean matchLower = false;

    /** Chấp nhận người ở bậc CAO hơn. */
    @Column(name = "match_higher", nullable = false)
    private boolean matchHigher = false;

    /** Chủ đề muốn nói (mã trong MatchTopics, tối đa 5). Rỗng = chủ đề nào cũng được. */
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private java.util.List<String> topics = new java.util.ArrayList<>();

    /** Tạo cài đặt mặc định cho một người dùng. */
    public UserPreference(Long userId) {
        this.userId = userId;
    }
}

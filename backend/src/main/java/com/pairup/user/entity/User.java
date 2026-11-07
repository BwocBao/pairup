package com.pairup.user.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Một dòng của bảng "users" (tạo bởi V1__create_users.sql). Mỗi người dùng là một đối tượng User.
 *
 * Entity là cầu nối giữa bảng SQL và đối tượng Java: Hibernate tự đổi qua lại, ta không viết SQL.
 * - @Getter/@Setter/@NoArgsConstructor (Lombok) tự sinh getter, setter và constructor rỗng.
 *   JPA BẮT BUỘC có constructor rỗng để tự tạo đối tượng khi đọc từ CSDL.
 * - Giá trị khởi tạo ở các trường (role = "USER"...) là giá trị mặc định khi ta tạo User mới bằng new.
 *
 * Lưu ý bảo mật: entity chứa passwordHash nên KHÔNG BAO GIỜ trả thẳng ra ngoài API; luôn đổi qua UserResponse.
 */
@Entity
@Table(name = "users")      // "user" là từ khóa của PostgreSQL nên bảng đặt tên số nhiều "users"
@Getter
@Setter
@NoArgsConstructor
public class User {

    /** Khóa chính. IDENTITY = để PostgreSQL tự tăng (cột BIGSERIAL), ta không tự đặt id. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Luôn lưu chữ thường (AuthService chuẩn hóa). Cột có ràng buộc UNIQUE nên không thể trùng email. */
    @Column(nullable = false, unique = true)
    private String email;

    /**
     * Đã nhập đúng mã xác nhận gửi qua email chưa. false thì KHÔNG đăng nhập được (403 EMAIL_NOT_VERIFIED) và
     * tài khoản bị xóa sau 24 giờ nếu vẫn chưa xác nhận (xem AccountCleanupJob).
     */
    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified = false;

    /** Kết quả băm BCrypt (bắt đầu bằng "$2a$", dài 60 ký tự). KHÔNG phải mật khẩu gốc. */
    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    /** Quyền: "USER" hoặc "ADMIN". Đưa vào access token (claim "role"). */
    @Column(nullable = false)
    private String role = "USER";

    /** Trạng thái: "ACTIVE" hoặc "BANNED". BANNED không đăng nhập hay làm mới token được. */
    @Column(nullable = false)
    private String status = "ACTIVE";

    /** Trình độ tiếng Anh (A1..C2). Lúc đăng ký chỉ nhận A1, B1 hoặc C1; sau này hệ thống tự nâng. */
    @Column(nullable = false)
    private String level;

    /**
     * Mục tiêu học (DAILY, TRAVEL, WORK, EXAM, FUN), nhiều giá trị.
     * Cột PostgreSQL kiểu mảng text[]; @JdbcTypeCode(SqlTypes.ARRAY) báo Hibernate đổi List<String>
     * thành mảng và ngược lại (nếu thiếu, Hibernate không hiểu kiểu cột này).
     */
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private List<String> goals = new ArrayList<>();

    /** Số phút luyện mỗi ngày: chỉ nhận 5, 10, 15 hoặc 30 (ProfileRules kiểm tra, cả khi đăng ký lẫn khi sửa hồ sơ). */
    @Column(name = "daily_goal_minutes", nullable = false)
    private int dailyGoalMinutes = 10;

    /**
     * Đường dẫn (https) tới ảnh đại diện trên Cloudinary; null nếu chưa có. Chỉ lưu URL, ảnh nằm ở Cloudinary
     * (xem AvatarService và CloudinaryImageStorage). URL có số phiên bản, đổi ảnh thì URL đổi nên app không bị dính ảnh cũ.
     */
    @Column(name = "avatar_url")
    private String avatarUrl;

    /**
     * Chuỗi ngày luyện (bảng users, V7). CHỈ ĐỌC từ entity (updatable = false): chúng được cập nhật bằng câu UPDATE riêng
     * (UserRepository.advanceStreak) và Hibernate không bao giờ ghi đè giá trị cũ đang giữ trong bộ nhớ khi lưu hồ sơ.
     * Muốn biết chuỗi còn sống không (đã đứt chưa) thì dùng GoalService.today, đừng đọc thẳng các trường này.
     */
    @Column(name = "streak_current", nullable = false, insertable = false, updatable = false)
    private int streakCurrent;

    @Column(name = "streak_best", nullable = false, insertable = false, updatable = false)
    private int streakBest;

    /** Ngày (giờ Việt Nam) gần nhất đã đạt mục tiêu; null nếu chưa từng đạt. */
    @Column(name = "last_goal_date", insertable = false, updatable = false)
    private java.time.LocalDate lastGoalDate;

    /** Instant = một thời điểm tuyệt đối (UTC), cột TIMESTAMPTZ. */
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    /**
     * Lần đổi trình độ gần nhất (lúc đăng ký thì bằng createdAt). Mốc để tính "tiến độ lên trình độ": số phút nói và chuỗi ngày
     * chỉ tính kể từ ngày này (xem ProgressService). Trình độ chỉ đi lên theo cơ chế tự nâng, người dùng không tự đổi.
     */
    @Column(name = "level_changed_at", nullable = false)
    private Instant levelChangedAt = Instant.now();

    /**
     * Lần mở phiên đăng nhập thành công gần nhất (null nếu chưa lần nào). CHỈ ĐỌC từ entity: ghi bằng câu UPDATE riêng (UserRepository.touchLastLogin)
     * để lưu hồ sơ không bao giờ ghi đè giá trị này bằng giá trị cũ đang giữ trong bộ nhớ.
     */
    @Column(name = "last_login_at", insertable = false, updatable = false)
    private Instant lastLoginAt;
}

package com.pairup.user.repository;

import com.pairup.user.entity.User;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Truy cập bảng users. Spring tự sinh phần cài đặt; bạn không viết SQL.
 * Các hàm bên dưới chỉ cần ĐẶT TÊN đúng quy tắc, Spring Data đọc tên hàm và tự sinh câu truy vấn.
 */
public interface UserRepository extends JpaRepository<User, Long> {

    /** "findByEmail" -> SELECT ... WHERE email = ?. Optional vì có thể không có ai (tránh null). */
    Optional<User> findByEmail(String email);

    /** "existsByEmail" -> kiểm tra có dòng nào có email này không (nhanh hơn tải cả đối tượng). */
    boolean existsByEmail(String email);

    /** Ghi lần đăng nhập thành công gần nhất (giờ hiện tại). Một câu UPDATE riêng, xem User.lastLoginAt. */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE users SET last_login_at = now() WHERE id = :userId", nativeQuery = true)
    int touchLastLogin(@Param("userId") Long userId);

    /** Đổi trạng thái tài khoản (ACTIVE hoặc BANNED) bằng một câu UPDATE có điều kiện; trả 1 nếu trạng thái thật sự đổi, 0 nếu đã đúng như vậy. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "UPDATE users SET status = :status WHERE id = :userId AND status <> :status", nativeQuery = true)
    int changeStatus(@Param("userId") Long userId, @Param("status") String status);

    /**
     * Xóa các tài khoản CHƯA xác nhận email và tạo trước {@code cutoff} (dùng cho việc dọn định kỳ).
     * Một câu DELETE duy nhất. Các bảng con (email_code, refresh_token, user_preference) được CSDL tự xóa theo
     * nhờ ràng buộc ON DELETE CASCADE, nên không cần xóa tay. Trả về số tài khoản đã xóa.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from User u where u.emailVerified = false and u.createdAt < :cutoff")
    int deleteUnverifiedCreatedBefore(@Param("cutoff") Instant cutoff);

    /**
     * Ghi nhận ngày {@code day} vừa ĐẠT mục tiêu (gọi đúng một lần trong ngày, xem DailyActivityRepository.markReached):
     * hôm qua đã đạt thì chuỗi +1, ngược lại bắt đầu lại từ 1; cập nhật kỷ lục. Điều kiện cuối chặn ghi lùi
     * (ghi bù ngày cũ sau ngày mới hơn không làm chuỗi lùi). Một câu UPDATE nguyên tử, không đọc rồi ghi.
     */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE users SET "
            + "streak_current = CASE WHEN last_goal_date = CAST(:day AS date) - 1 THEN streak_current + 1 ELSE 1 END, "
            + "streak_best = GREATEST(streak_best, CASE WHEN last_goal_date = CAST(:day AS date) - 1 THEN streak_current + 1 ELSE 1 END), "
            + "last_goal_date = :day "
            + "WHERE id = :userId AND (last_goal_date IS NULL OR last_goal_date < :day)", nativeQuery = true)
    int advanceStreak(@Param("userId") Long userId, @Param("day") LocalDate day);

    /** Xóa chuỗi và kỷ lục của một người (chỉ dùng cho công cụ phát triển). */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE users SET streak_current = 0, streak_best = 0, last_goal_date = NULL WHERE id = :userId", nativeQuery = true)
    int resetStreak(@Param("userId") Long userId);
}

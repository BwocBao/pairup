package com.pairup.user.repository;

import com.pairup.user.entity.User;
import java.time.Instant;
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

    /**
     * Xóa các tài khoản CHƯA xác nhận email và tạo trước {@code cutoff} (dùng cho việc dọn định kỳ).
     * Một câu DELETE duy nhất. Các bảng con (email_code, refresh_token, user_preference) được CSDL tự xóa theo
     * nhờ ràng buộc ON DELETE CASCADE, nên không cần xóa tay. Trả về số tài khoản đã xóa.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from User u where u.emailVerified = false and u.createdAt < :cutoff")
    int deleteUnverifiedCreatedBefore(@Param("cutoff") Instant cutoff);
}

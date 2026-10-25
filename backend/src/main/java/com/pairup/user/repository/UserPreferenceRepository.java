package com.pairup.user.repository;

import com.pairup.user.entity.UserPreference;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Truy cập bảng user_preference. Khóa chính là userId (Long) nên findById(userId) tìm cài đặt của một người. */
public interface UserPreferenceRepository extends JpaRepository<UserPreference, Long> {

    /**
     * Tạo dòng cài đặt MẶC ĐỊNH cho người này NẾU CHƯA CÓ; đã có rồi thì không làm gì (không lỗi). Trả 1 nếu vừa tạo, 0 nếu đã có.
     *
     * VÌ SAO KHÔNG DÙNG save(new UserPreference(userId)): hai yêu cầu đầu tiên đến CÙNG LÚC đều thấy "chưa có" rồi cùng chèn;
     * yêu cầu chậm hơn đụng khóa chính và ném lỗi (người dùng nhận 500). Câu lệnh này giao cho PostgreSQL phân xử trong
     * một bước: "ON CONFLICT DO NOTHING" nghĩa là nếu đã có người chèn trước thì bỏ qua lặng lẽ. Yêu cầu chèn sau sẽ chờ
     * yêu cầu chèn trước xong rồi mới chạy, nên không bao giờ có hai dòng và không có lỗi.
     *
     * Chỉ ghi mỗi user_id: các cột còn lại lấy giá trị DEFAULT khai báo trong V3 (khớp với giá trị mặc định trong lớp UserPreference).
     */
    @Modifying
    @Query(value = "insert into user_preference (user_id) values (:userId) on conflict (user_id) do nothing",
            nativeQuery = true)
    int insertIfAbsent(@Param("userId") Long userId);
}

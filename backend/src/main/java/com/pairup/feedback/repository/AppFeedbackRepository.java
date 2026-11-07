package com.pairup.feedback.repository;

import com.pairup.feedback.entity.AppFeedback;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Bảng app_feedback. */
public interface AppFeedbackRepository extends JpaRepository<AppFeedback, Long> {

    /** Góp ý {@code id} có phải của người {@code userId} không (chỉ chủ góp ý mới được đính kèm ảnh). */
    boolean existsByIdAndUserId(Long id, Long userId);

    /**
     * Ghi đường dẫn ảnh chụp màn hình của góp ý. Một câu lệnh ngắn, tự có giao dịch riêng: FeedbackService cố ý KHÔNG bọc giao dịch quanh cả quá trình
     * tải ảnh (gọi mạng sang Cloudinary chậm, không được giữ kết nối CSDL trong lúc đó).
     */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update AppFeedback f set f.screenshotUrl = :url where f.id = :id")
    int setScreenshotUrl(@Param("id") Long id, @Param("url") String url);
}

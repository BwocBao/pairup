package com.pairup.auth.repository;

import com.pairup.auth.entity.EmailCode;
import com.pairup.auth.entity.EmailCode.Purpose;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Truy cập bảng email_code. */
public interface EmailCodeRepository extends JpaRepository<EmailCode, Long> {

    /**
     * Mã MỚI NHẤT còn dùng được của một người theo mục đích: chưa dùng (used_at rỗng) và chưa hết hạn.
     * Khóa dòng (FOR UPDATE) để hai yêu cầu nhập mã cùng lúc cộng số lần sai lần lượt, không bị mất lượt đếm.
     * Chỉ chạy được trong một giao dịch.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<EmailCode> findFirstByUserIdAndPurposeAndUsedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
            Long userId, Purpose purpose, Instant now);

    /** Tìm dòng theo băm của resetToken và khóa dòng, để một resetToken chỉ dùng được một lần dù bị gửi trùng. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<EmailCode> findByResetTokenHash(String resetTokenHash);

    /**
     * Hủy mọi mã đang mở của một người theo mục đích. Gọi trước khi cấp mã mới, để CHỈ mã mới nhất hợp lệ
     * (người dùng bấm "gửi lại" thì mã cũ hết tác dụng).
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update EmailCode c set c.usedAt = :now where c.userId = :userId and c.purpose = :purpose and c.usedAt is null")
    int invalidateOpen(@Param("userId") Long userId, @Param("purpose") Purpose purpose, @Param("now") Instant now);

    /** Xóa các mã đã hết hạn trước {@code cutoff} (dọn định kỳ). Trả về số dòng đã xóa. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from EmailCode c where c.expiresAt < :cutoff")
    int deleteExpiredBefore(@Param("cutoff") Instant cutoff);
}

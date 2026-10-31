package com.pairup.auth.repository;

import com.pairup.auth.entity.RefreshToken;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Truy cập bảng refresh_token. Chỉ cần khai báo interface, Spring tự sinh phần cài đặt lúc chạy.
 * JpaRepository cho sẵn save, findById, delete... không cần viết.
 */
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    /**
     * Tìm token theo bản băm VÀ KHÓA dòng dữ liệu đó (Pessimistic Lock).
     *
     * TẠI SAO PHẢI KHÓA? (Chống thảm họa nhân bản Token do Race Condition)
     * - Nếu mạng lag, app gửi 2 request Refresh Token lên cùng lúc:
     *   + KHÔNG CÓ KHÓA: Cả 2 luồng cùng thấy token "chưa dùng" -> Cùng cấp 2 token mới song song -> Lỗ hổng bảo mật.
     *   + CÓ KHÓA: Database thêm lệnh "FOR UPDATE". Luồng 1 vào sẽ khóa cửa lại.
     *     Luồng 2 phải đứng ngoài đợi luồng 1 chạy xong, lưu trạng thái "đã dùng" và mở cửa.
     *     Lúc này luồng 2 mới được vào đọc, phát hiện token "đã dùng" và đá văng hoặc thu hồi!
     *
     * Lưu ý: Chỉ hoạt động bên trong một giao dịch (@Transactional ở RefreshTokenService).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /**
     * Thu hồi MỌI token chưa bị thu hồi của một họ (một thiết bị), bằng MỘT câu UPDATE.
     *
     * GIẢI THÍCH CÁC CỜ BẮT BUỘC:
     * - @Modifying: Báo cho Spring biết đây là lệnh thay đổi dữ liệu (UPDATE), không phải lấy dữ liệu (SELECT).
     *
     * - flushAutomatically = true: (Đồng bộ trước) Đẩy mọi thay đổi đang treo trong RAM xuống Database
     *   TRƯỚC KHI bắn câu UPDATE này, để đảm bảo không bị đè dữ liệu, sai thứ tự.
     *
     * - clearAutomatically = true: (Dọn dẹp sau) Xóa sạch bộ nhớ đệm (Cache) của Hibernate SAU KHI chạy.
     *   Cực kỳ quan trọng! Lệnh UPDATE này chọc thẳng xuống Database, không thông qua Cache.
     *   Nếu không xóa Cache, các dòng code sau đó truy vấn lại Token sẽ bị "ảo giác", lấy nhầm dữ liệu
     *   cũ mèm trong RAM (lúc chưa bị update).
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update RefreshToken t set t.revokedAt = :now where t.familyId = :familyId and t.revokedAt is null")
    int revokeFamily(@Param("familyId") UUID familyId, @Param("now") Instant now);

    /**
     * Các token còn dùng được của một người, mới nhất trước. Spring đọc tên hàm: userId = ? VÀ usedAt rỗng
     * VÀ revokedAt rỗng VÀ expiresAt > now, sắp theo createdAt giảm dần.
     * Dùng cho màn "Thiết bị đăng nhập". Lưu ý một thiết bị (họ) có thể có HAI token còn dùng khi vừa xảy ra
     * làm mới trùng trong thời gian ân hạn, nên người gọi phải gộp theo họ (xem SessionService).
     */
    List<RefreshToken> findByUserIdAndUsedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
            Long userId, Instant now);

    /** Họ này có thuộc người này không? Dùng để chặn người dùng đăng xuất thiết bị của NGƯỜI KHÁC. */
    boolean existsByUserIdAndFamilyId(Long userId, UUID familyId);

    /**
     * Các "họ" (thiết bị) còn hiệu lực của một người, TRỪ họ {@code keepFamilyId}: còn ít nhất một refresh token chưa bị thu hồi.
     * Dùng để đăng xuất mọi thiết bị khác mà giữ lại thiết bị đang cầm.
     */
    @Query("select distinct t.familyId from RefreshToken t where t.userId = :userId and t.familyId <> :keepFamilyId and t.revokedAt is null")
    List<UUID> findActiveFamiliesExcept(@Param("userId") Long userId, @Param("keepFamilyId") UUID keepFamilyId);

    /** Giống revokeFamily nhưng thu hồi mọi token của MỘT NGƯỜI (đăng xuất mọi thiết bị). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update RefreshToken t set t.revokedAt = :now where t.userId = :userId and t.revokedAt is null")
    int revokeAllOfUser(@Param("userId") Long userId, @Param("now") Instant now);
}

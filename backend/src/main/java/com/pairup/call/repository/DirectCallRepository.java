package com.pairup.call.repository;

import com.pairup.call.entity.DirectCall;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Bảng direct_call. Mọi lần ĐỔI TRẠNG THÁI là một câu UPDATE có điều kiện trên trạng thái hiện tại ("chỉ chuyển RINGING thành ACCEPTED
 * NẾU còn RINGING và chưa hết hạn") và trả số dòng đổi: 1 nghĩa là mình là người thắng, 0 nghĩa là đã có việc khác xảy ra trước (người gọi vừa hủy,
 * vừa hết hạn...). Nhờ vậy nhận, hủy, hết hạn xảy ra cùng lúc thì đúng MỘT việc thắng và chỉ người thắng mới gửi sự kiện, ghi thông báo, ghi phút luyện.
 *
 * Các câu đổi trạng thái dùng clearAutomatically để lần đọc lại ngay sau đó thấy dữ liệu mới (không trả bản cũ còn nhớ trong giao dịch).
 * Chỉ gọi trong giao dịch của CallService, nơi không có thực thể nào đang được sửa dở.
 *
 * Giờ ({@code now}) luôn do code truyền vào chứ không dùng now() của PostgreSQL, để cả vòng đời dùng một đồng hồ.
 */
public interface DirectCallRepository extends JpaRepository<DirectCall, UUID> {

    // ------------------------------------------------------------------ tạo

    /** Tạo cuộc gọi đang đổ chuông, hết hạn lúc {@code expiresAt}. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "INSERT INTO direct_call (id, conversation_id, caller_id, callee_id, status, created_at, expires_at) "
            + "VALUES (:id, :conversationId, :callerId, :calleeId, 'RINGING', :now, :expiresAt)", nativeQuery = true)
    int insertRinging(@Param("id") UUID id, @Param("conversationId") Long conversationId, @Param("callerId") Long callerId,
                      @Param("calleeId") Long calleeId, @Param("now") Instant now, @Param("expiresAt") Instant expiresAt);

    /** Ghi lại một lần gọi mà người nhận đang bận: tạo sẵn ở trạng thái BUSY và đã kết thúc, không đổ chuông. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "INSERT INTO direct_call (id, conversation_id, caller_id, callee_id, status, created_at, expires_at, ended_at) "
            + "VALUES (:id, :conversationId, :callerId, :calleeId, 'BUSY', :now, :now, :now)", nativeQuery = true)
    int insertBusy(@Param("id") UUID id, @Param("conversationId") Long conversationId, @Param("callerId") Long callerId,
                   @Param("calleeId") Long calleeId, @Param("now") Instant now);

    // ------------------------------------------------------------------ đổi trạng thái (trả 1 nếu thắng, 0 nếu đã có việc khác xảy ra trước)

    /** Người nhận bấm nhận: RINGING -> ACCEPTED, chỉ khi chưa hết hạn. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE direct_call SET status = 'ACCEPTED', accepted_at = :now "
            + "WHERE id = :id AND callee_id = :userId AND status = 'RINGING' AND expires_at > :now", nativeQuery = true)
    int accept(@Param("id") UUID id, @Param("userId") Long userId, @Param("now") Instant now);

    /** Người nhận từ chối: RINGING -> REJECTED, chỉ khi chưa hết hạn (hết hạn rồi thì để việc quét ghi EXPIRED và cuộc gọi lỡ). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE direct_call SET status = 'REJECTED', ended_at = :now "
            + "WHERE id = :id AND callee_id = :userId AND status = 'RINGING' AND expires_at > :now", nativeQuery = true)
    int reject(@Param("id") UUID id, @Param("userId") Long userId, @Param("now") Instant now);

    /** Người gọi hủy khi chưa ai nhận: RINGING -> CANCELLED. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE direct_call SET status = 'CANCELLED', ended_at = :now "
            + "WHERE id = :id AND caller_id = :userId AND status = 'RINGING'", nativeQuery = true)
    int cancel(@Param("id") UUID id, @Param("userId") Long userId, @Param("now") Instant now);

    /** Một trong hai người kết thúc cuộc đang gọi: ACCEPTED -> ENDED. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE direct_call SET status = 'ENDED', ended_at = :now "
            + "WHERE id = :id AND status = 'ACCEPTED' AND (caller_id = :userId OR callee_id = :userId)", nativeQuery = true)
    int end(@Param("id") UUID id, @Param("userId") Long userId, @Param("now") Instant now);

    // ------------------------------------------------------------------ quét và đóng hàng loạt (trả mã các cuộc VỪA được đổi)

    /** Cuộc đổ chuông đã quá hạn (mọi cuộc trò chuyện): RINGING -> EXPIRED. */
    @Query(value = "UPDATE direct_call SET status = 'EXPIRED', ended_at = :now "
            + "WHERE status = 'RINGING' AND expires_at <= :now RETURNING id", nativeQuery = true)
    List<UUID> expireDue(@Param("now") Instant now);

    /** Như {@link #expireDue} nhưng chỉ trong một cuộc trò chuyện (trước khi tạo cuộc gọi mới, để cuộc quá hạn chưa kịp quét không chắn đường). */
    @Query(value = "UPDATE direct_call SET status = 'EXPIRED', ended_at = :now "
            + "WHERE conversation_id = :conversationId AND status = 'RINGING' AND expires_at <= :now RETURNING id", nativeQuery = true)
    List<UUID> expireDueIn(@Param("conversationId") Long conversationId, @Param("now") Instant now);

    /** Cuộc đang gọi từ trước {@code cutoff} (bị kẹt vì một máy sập, không ai bấm kết thúc): ACCEPTED -> ENDED. */
    @Query(value = "UPDATE direct_call SET status = 'ENDED', ended_at = :now "
            + "WHERE status = 'ACCEPTED' AND accepted_at < :cutoff RETURNING id", nativeQuery = true)
    List<UUID> endStale(@Param("cutoff") Instant cutoff, @Param("now") Instant now);

    /** Khi một người chặn người kia: hủy cuộc đang đổ chuông giữa hai người. */
    @Query(value = "UPDATE direct_call SET status = 'CANCELLED', ended_at = :now "
            + "WHERE conversation_id = :conversationId AND status = 'RINGING' RETURNING id", nativeQuery = true)
    List<UUID> cancelRingingIn(@Param("conversationId") Long conversationId, @Param("now") Instant now);

    /** Khi một người chặn người kia: kết thúc cuộc đang gọi giữa hai người. */
    @Query(value = "UPDATE direct_call SET status = 'ENDED', ended_at = :now "
            + "WHERE conversation_id = :conversationId AND status = 'ACCEPTED' RETURNING id", nativeQuery = true)
    List<UUID> endAcceptedIn(@Param("conversationId") Long conversationId, @Param("now") Instant now);

    // ------------------------------------------------------------------ đọc

    /** Cuộc gọi đang hoạt động (đổ chuông hoặc đang gọi) của một cuộc trò chuyện; tối đa một nhờ chỉ mục duy nhất. */
    @Query("select c from DirectCall c where c.conversationId = :conversationId and c.status in ('RINGING', 'ACCEPTED')")
    java.util.Optional<DirectCall> findActiveIn(@Param("conversationId") Long conversationId);

    /** Các cuộc gọi đang hoạt động (đổ chuông hoặc đang gọi) của một người, ở vai người gọi hay người nhận (dùng khi khóa tài khoản). */
    @Query("select c from DirectCall c where (c.callerId = :userId or c.calleeId = :userId) and c.status in ('RINGING', 'ACCEPTED')")
    List<DirectCall> findActiveOf(@Param("userId") Long userId);

    /**
     * Người này đang BẬN không: có cuộc đang gọi, hoặc cuộc đang đổ chuông CHƯA hết hạn, ở vai người gọi hay người nhận.
     * Cuộc đổ chuông đã quá hạn mà chưa kịp quét thì không tính là bận.
     */
    @Query(value = "SELECT EXISTS (SELECT 1 FROM direct_call WHERE (caller_id = :userId OR callee_id = :userId) "
            + "AND (status = 'ACCEPTED' OR (status = 'RINGING' AND expires_at > :now)))", nativeQuery = true)
    boolean existsActiveFor(@Param("userId") Long userId, @Param("now") Instant now);

    /**
     * Khóa tư vấn (advisory lock) theo người dùng, giữ tới hết giao dịch. Hai người cùng gọi cho một người thứ ba (hoặc gọi nhau) phải xếp hàng
     * qua khóa này: mỗi người kiểm tra "đang bận không" và tạo cuộc gọi trong lúc giữ khóa của CẢ HAI người, nên không thể cùng lọt vào.
     * Luôn khóa theo thứ tự id tăng dần để hai giao dịch không chờ nhau mãi (bế tắc). Không khóa dòng users nên không cản việc khác sửa hồ sơ.
     */
    @Query(value = "SELECT count(*) FROM (SELECT pg_advisory_xact_lock(CAST(7001 AS integer), CAST(:userId AS integer))) t", nativeQuery = true)
    int lockUser(@Param("userId") Long userId);
}

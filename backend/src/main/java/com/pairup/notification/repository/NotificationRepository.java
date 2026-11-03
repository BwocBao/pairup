package com.pairup.notification.repository;

import com.pairup.notification.entity.Notification;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Bảng notification: phần GHI của kết bạn và cuộc gọi, phần ĐỌC cho màn Thông báo (danh sách, đánh dấu đã đọc). */
public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /** Thêm một thông báo cho {@code userId}; {@code actorId} là người gây ra nó, {@code conversationId} là cuộc trò chuyện liên quan. */
    @Modifying(flushAutomatically = true)
    @Query(value = "INSERT INTO notification (user_id, type, actor_id, conversation_id) VALUES (:userId, :type, :actorId, :conversationId)",
            nativeQuery = true)
    int add(@Param("userId") Long userId, @Param("type") String type, @Param("actorId") Long actorId,
            @Param("conversationId") Long conversationId);

    /**
     * Một trang thông báo của {@code userId}, MỚI NHẤT TRƯỚC, chỉ những cái có mã nhỏ hơn {@code before} (phân trang theo mã, không bị lệch khi có thông báo mới).
     * {@code unreadOnly} = true thì chỉ lấy cái chưa đọc (bộ lọc "Chưa đọc").
     */
    @Query("select n from Notification n where n.userId = :userId and n.id < :before and (:unreadOnly = false or n.readAt is null) order by n.id desc")
    List<Notification> page(@Param("userId") Long userId, @Param("before") Long before, @Param("unreadOnly") boolean unreadOnly, Pageable pageable);

    /** Xóa mọi thông báo tạo trước {@code before} (việc dọn định kỳ, xem NotificationCleanupJob). Trả số dòng đã xóa. */
    @Modifying(flushAutomatically = true)
    @Query(value = "DELETE FROM notification WHERE created_at < :before", nativeQuery = true)
    int deleteCreatedBefore(@Param("before") Instant before);

    /** Số thông báo chưa đọc của một người (dùng chỉ mục từng phần trên các dòng chưa đọc). */
    @Query("select count(n) from Notification n where n.userId = :userId and n.readAt is null")
    long countUnread(@Param("userId") Long userId);

    /** Đánh dấu một thông báo của {@code userId} là đã đọc. Trả 1 nếu thông báo thuộc về người này (kể cả đã đọc từ trước, giữ nguyên giờ đọc đầu tiên), 0 nếu không phải của họ. */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE notification SET read_at = COALESCE(read_at, now()) WHERE id = :id AND user_id = :userId", nativeQuery = true)
    int markRead(@Param("id") Long id, @Param("userId") Long userId);

    /** Đánh dấu mọi thông báo chưa đọc của một người là đã đọc. Trả số thông báo vừa đổi. */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE notification SET read_at = now() WHERE user_id = :userId AND read_at IS NULL", nativeQuery = true)
    int markAllRead(@Param("userId") Long userId);

    /**
     * Đóng mọi lời mời kết bạn còn chờ của một cuộc trò chuyện (đặt resolved_at): app ẩn nút Chấp nhận / Từ chối, chỉ còn dòng kết quả.
     * Gọi khi lời mời được đồng ý, bị từ chối, hoặc hai người bấm kết bạn cùng lúc rồi thành bạn ngay.
     */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE notification SET resolved_at = now() "
            + "WHERE conversation_id = :conversationId AND type = 'FRIEND_REQUEST' AND resolved_at IS NULL", nativeQuery = true)
    int resolveFriendRequests(@Param("conversationId") Long conversationId);

    /**
     * Đóng mọi cuộc gọi lỡ còn mở của một cuộc trò chuyện (đặt resolved_at): app ẩn nút "Mời luyện lại", chỉ còn dòng "đã lỡ cuộc gọi".
     * Gọi khi hai người đã liên lạc được (một cuộc gọi được nhận hoặc bị từ chối), và trước khi ghi một cuộc gọi lỡ MỚI, để mỗi cuộc trò chuyện
     * chỉ có MỘT nút mời gọi lại, ở cuộc gọi lỡ mới nhất.
     */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE notification SET resolved_at = now() "
            + "WHERE conversation_id = :conversationId AND type = 'MISSED_CALL' AND resolved_at IS NULL", nativeQuery = true)
    int resolveMissedCalls(@Param("conversationId") Long conversationId);
}

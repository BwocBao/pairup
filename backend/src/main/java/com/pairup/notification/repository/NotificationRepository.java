package com.pairup.notification.repository;

import com.pairup.notification.entity.Notification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Bảng notification. Hiện chỉ có phần GHI của chức năng kết bạn; phần đọc danh sách làm cùng chức năng Thông báo. */
public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /** Thêm một thông báo cho {@code userId}; {@code actorId} là người gây ra nó, {@code conversationId} là cuộc trò chuyện liên quan. */
    @Modifying(flushAutomatically = true)
    @Query(value = "INSERT INTO notification (user_id, type, actor_id, conversation_id) VALUES (:userId, :type, :actorId, :conversationId)",
            nativeQuery = true)
    int add(@Param("userId") Long userId, @Param("type") String type, @Param("actorId") Long actorId,
            @Param("conversationId") Long conversationId);

    /**
     * Đóng mọi lời mời kết bạn còn chờ của một cuộc trò chuyện (đặt resolved_at): app ẩn nút Chấp nhận / Từ chối, chỉ còn dòng kết quả.
     * Gọi khi lời mời được đồng ý, bị từ chối, hoặc hai người bấm kết bạn cùng lúc rồi thành bạn ngay.
     */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE notification SET resolved_at = now() "
            + "WHERE conversation_id = :conversationId AND type = 'FRIEND_REQUEST' AND resolved_at IS NULL", nativeQuery = true)
    int resolveFriendRequests(@Param("conversationId") Long conversationId);
}

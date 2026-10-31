package com.pairup.chat.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.DynamicUpdate;

/**
 * Một dòng của bảng "conversation" (V6__chat.sql): cuộc trò chuyện giữa ĐÚNG HAI người. Mỗi cặp chỉ có một cuộc trò chuyện.
 *
 * userAId luôn NHỎ HƠN userBId (ràng buộc CHECK trong CSDL), nên cặp (3, 7) và (7, 3) cùng ra một dòng, không bao giờ trùng.
 * pairKey = "3:7" là khóa duy nhất của cặp, để chống tạo trùng khi hai người cùng bấm một lúc (xem ConversationRepository.insertIfAbsent).
 *
 * Dòng này được TẠO bằng câu lệnh native "chèn nếu chưa có" chứ không qua save(), nên lớp này chủ yếu dùng để ĐỌC.
 * Các cột friendStatus, requestedBy, friendsSince là trạng thái kết bạn của cặp (NONE, REQUESTED, FRIENDS); chỉ FriendService được sửa chúng,
 * luôn sau khi đã nạp dòng này kèm khóa ghi (ConversationRepository.findByIdForUpdate).
 */
@Entity
@DynamicUpdate     // chỉ ghi các cột thật sự đổi, để việc sửa trạng thái bạn bè không ghi đè các cột khác (ví dụ mốc tin mới nhất)
@Table(name = "conversation")
@Getter
@Setter
@NoArgsConstructor
public class Conversation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_a_id", nullable = false)
    private Long userAId;

    @Column(name = "user_b_id", nullable = false)
    private Long userBId;

    @Column(name = "pair_key", nullable = false)
    private String pairKey;

    /** NONE (chưa là bạn) | REQUESTED (có lời mời đang chờ, người gửi ở requestedBy) | FRIENDS (đã là bạn). */
    @Column(name = "friend_status", nullable = false)
    private String friendStatus = "NONE";

    /** Người gửi lời mời kết bạn đang chờ (chỉ có ý nghĩa khi friendStatus = REQUESTED). */
    @Column(name = "requested_by")
    private Long requestedBy;

    @Column(name = "friends_since")
    private Instant friendsSince;

    /** Lúc có tin nhắn mới nhất; rỗng nếu chưa có tin nào. Dùng để sắp danh sách. */
    @Column(name = "last_message_at")
    private Instant lastMessageAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** true nếu do ghép cặp tạo (V11): ẩn khỏi danh sách cho tới khi có tin / kết bạn / đang trong buổi ghép. Chỉ đọc, đặt khi chèn bằng SQL. */
    @Column(name = "from_match", nullable = false, insertable = false, updatable = false)
    private boolean fromMatch;

    /** Người này có thuộc cuộc trò chuyện không. Kiểm tra QUYỀN TRUY CẬP: mọi API đều gọi trước khi đọc/ghi gì. */
    public boolean hasMember(Long userId) {
        return userId != null && (userId.equals(userAId) || userId.equals(userBId));
    }

    /** Id của "người kia" (không phải {@code me}). Chỉ gọi sau khi đã chắc {@code me} thuộc cuộc trò chuyện. */
    public Long peerOf(Long me) {
        return me.equals(userAId) ? userBId : userAId;
    }

    /** Khóa duy nhất của một cặp: số nhỏ trước, ví dụ pairKey(7, 3) = "3:7". */
    public static String pairKey(Long x, Long y) {
        return Math.min(x, y) + ":" + Math.max(x, y);
    }
}

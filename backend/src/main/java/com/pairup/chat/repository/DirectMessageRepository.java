package com.pairup.chat.repository;

import com.pairup.chat.entity.DirectMessage;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Truy cập bảng direct_message. */
public interface DirectMessageRepository extends JpaRepository<DirectMessage, Long> {

    /** Số tin chưa đọc của một cuộc trò chuyện (kết quả của countUnread). */
    interface UnreadCount {
        Long getConversationId();

        Long getCnt();
    }

    /**
     * Ghi tin nhắn NẾU người gửi này chưa từng gửi tin có cùng clientMsgId. Trả 1 nếu vừa ghi, 0 nếu đã có (gửi trùng).
     * "ON CONFLICT DO NOTHING" nên gửi trùng, kể cả hai yêu cầu cùng lúc, không tạo tin thứ hai và không gây lỗi.
     */
    @Modifying
    @Query(value = "insert into direct_message (conversation_id, sender_id, content, client_msg_id)"
            + " values (:conversationId, :senderId, :content, :clientMsgId)"
            + " on conflict (sender_id, client_msg_id) do nothing", nativeQuery = true)
    int insertIfAbsent(@Param("conversationId") Long conversationId, @Param("senderId") Long senderId,
                       @Param("content") String content, @Param("clientMsgId") String clientMsgId);

    Optional<DirectMessage> findBySenderIdAndClientMsgId(Long senderId, String clientMsgId);

    /** Trang tin MỚI NHẤT của cuộc trò chuyện, mới nhất trước. */
    List<DirectMessage> findByConversationIdOrderByIdDesc(Long conversationId, Pageable page);

    /** Trang tin CŨ HƠN tin số {@code before}, mới nhất trước (cuộn lên xem lịch sử). */
    List<DirectMessage> findByConversationIdAndIdLessThanOrderByIdDesc(Long conversationId, Long before, Pageable page);

    /** Các tin MỚI HƠN tin số {@code after}, cũ nhất trước (lấy bù sau khi mất kết nối). */
    List<DirectMessage> findByConversationIdAndIdGreaterThanOrderByIdAsc(Long conversationId, Long after, Pageable page);

    /**
     * Đánh dấu ĐÃ ĐỌC mọi tin do NGƯỜI KIA gửi (không phải {@code me}) có id không vượt {@code upTo} mà chưa đọc.
     * Trả số tin vừa đánh dấu. Gọi lại thì trả 0 (không đổi gì).
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "update direct_message set read_at = now() where conversation_id = :conversationId"
            + " and sender_id <> :me and read_at is null and id <= :upTo", nativeQuery = true)
    int markRead(@Param("conversationId") Long conversationId, @Param("me") Long me, @Param("upTo") Long upTo);

    /** Tin cuối cùng của mỗi cuộc trò chuyện trong danh sách, bằng MỘT câu truy vấn (tránh gọi N lần). */
    @Query(value = "select distinct on (conversation_id) * from direct_message where conversation_id in (:ids)"
            + " order by conversation_id, id desc", nativeQuery = true)
    List<DirectMessage> findLastOf(@Param("ids") List<Long> conversationIds);

    /** Số tin chưa đọc (do người kia gửi) của mỗi cuộc trò chuyện trong danh sách, bằng MỘT câu truy vấn. */
    @Query(value = "select conversation_id as conversationId, count(*) as cnt from direct_message"
            + " where conversation_id in (:ids) and sender_id <> :me and read_at is null"
            + " group by conversation_id", nativeQuery = true)
    List<UnreadCount> countUnread(@Param("ids") List<Long> conversationIds, @Param("me") Long me);
}

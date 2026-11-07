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

    /**
     * Ghi TIN ẢNH (type IMAGE, content rỗng) nếu người gửi này chưa từng gửi tin có cùng clientMsgId; cùng cách với {@link #insertIfAbsent}
     * (trả 1 nếu vừa ghi, 0 nếu đã có). Ảnh đã được tải lên kho ảnh TRƯỚC khi gọi hàm này (nếu trả 0 thì nơi gọi phải xóa ảnh vừa tải, vì tin trùng đã có ảnh riêng).
     */
    @Modifying
    @Query(value = "insert into direct_message (conversation_id, sender_id, content, client_msg_id, type, image_url, image_name)"
            + " values (:conversationId, :senderId, '', :clientMsgId, 'IMAGE', :imageUrl, :imageName)"
            + " on conflict (sender_id, client_msg_id) do nothing", nativeQuery = true)
    int insertImageIfAbsent(@Param("conversationId") Long conversationId, @Param("senderId") Long senderId, @Param("clientMsgId") String clientMsgId,
                            @Param("imageUrl") String imageUrl, @Param("imageName") String imageName);

    /**
     * SỬA tin chữ: đặt nội dung mới, nhớ nội dung gốc ở lần sửa đầu tiên, ghi giờ sửa. Chỉ thành công (trả 1) khi tin là CỦA {@code me}, là tin chữ, chưa thu hồi và còn trong thời hạn
     * sửa ({@code createdAt > notBefore}). Trả 0 nếu một điều kiện không thỏa (nơi gọi đọc lại dòng để biết lý do). Một câu lệnh nên hai lần sửa cùng lúc không làm hỏng nội dung gốc.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "update direct_message set original_content = coalesce(original_content, content), content = :content, edited_at = now()"
            + " where id = :id and conversation_id = :conversationId and sender_id = :me and type = 'TEXT' and deleted_at is null"
            + " and created_at > :notBefore", nativeQuery = true)
    int edit(@Param("id") Long id, @Param("conversationId") Long conversationId, @Param("me") Long me, @Param("content") String content,
             @Param("notBefore") java.time.Instant notBefore);

    /**
     * THU HỒI tin của {@code me}: đặt deleted_at. {@code wipe} = true thì xóa thật nội dung, bản gốc và ảnh (ảnh đã được xóa trên kho ảnh trước đó); false thì giữ lại để admin xem
     * (người kia đã báo cáo người gửi). Chỉ tác dụng với tin của mình và chưa thu hồi; trả 1 nếu vừa thu hồi, 0 nếu không (đã thu hồi từ trước).
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "update direct_message set deleted_at = now(),"
            + " content = case when :wipe then '' else content end,"
            + " original_content = case when :wipe then null else original_content end,"
            + " image_url = case when :wipe then null else image_url end,"
            + " image_name = case when :wipe then null else image_name end"
            + " where id = :id and conversation_id = :conversationId and sender_id = :me and deleted_at is null", nativeQuery = true)
    int markDeleted(@Param("id") Long id, @Param("conversationId") Long conversationId, @Param("me") Long me, @Param("wipe") boolean wipe);

    /**
     * {@code reporterId} đã báo cáo {@code reportedId} (bất kỳ báo cáo nào, trạng thái nào)? Dùng để quyết định thu hồi tin có xóa thật không: người kia đã báo cáo người gửi thì tin
     * có thể là bằng chứng, nên giữ lại cho admin. Báo cáo từ buổi ghép cặp hay từ khung chat đều tính, vì cùng nhắm vào cùng một cặp người.
     */
    @Query(value = "select exists (select 1 from report where reporter_id = :reporterId and reported_id = :reportedId)", nativeQuery = true)
    boolean hasReport(@Param("reporterId") Long reporterId, @Param("reportedId") Long reportedId);

    Optional<DirectMessage> findBySenderIdAndClientMsgId(Long senderId, String clientMsgId);

    /** Một tin của một cuộc trò chuyện (không thuộc cuộc trò chuyện đó thì rỗng: không cho đoán mã tin của cuộc khác). */
    Optional<DirectMessage> findByIdAndConversationId(Long id, Long conversationId);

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

    /** Số tin chưa đọc (do người kia gửi) của mỗi cuộc trò chuyện trong danh sách, bằng MỘT câu truy vấn. Tin đã thu hồi không tính. */
    @Query(value = "select conversation_id as conversationId, count(*) as cnt from direct_message"
            + " where conversation_id in (:ids) and sender_id <> :me and read_at is null and deleted_at is null"
            + " group by conversation_id", nativeQuery = true)
    List<UnreadCount> countUnread(@Param("ids") List<Long> conversationIds, @Param("me") Long me);
}

package com.pairup.chat.repository;

import com.pairup.chat.entity.Conversation;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Truy cập bảng conversation. */
public interface ConversationRepository extends JpaRepository<Conversation, Long> {

    /**
     * Tạo cuộc trò chuyện cho cặp này NẾU CHƯA CÓ (đã có thì không làm gì, không lỗi). Trả 1 nếu vừa tạo, 0 nếu đã có.
     * Dùng "ON CONFLICT DO NOTHING" để hai yêu cầu tạo cùng lúc không đụng nhau (cùng cách với cài đặt người dùng):
     * yêu cầu đến sau chờ yêu cầu trước xong rồi bỏ qua, nên chỉ có đúng một dòng và không ai nhận lỗi 500.
     * Tham số a phải NHỎ HƠN b (CSDL có ràng buộc CHECK).
     */
    @Modifying
    @Query(value = "insert into conversation (user_a_id, user_b_id, pair_key) values (:a, :b, :key)"
            + " on conflict (pair_key) do nothing", nativeQuery = true)
    int insertIfAbsent(@Param("a") Long a, @Param("b") Long b, @Param("key") String pairKey);

    /**
     * Như {@link #insertIfAbsent} nhưng đánh dấu cuộc trò chuyện do GHÉP CẶP tạo (from_match = true, xem V11): bị ẩn khỏi danh sách cho tới khi có tin,
     * có kết bạn, hoặc đang trong một buổi ghép. Cuộc trò chuyện đã có thì giữ nguyên (không đổi cờ).
     */
    @Modifying
    @Query(value = "insert into conversation (user_a_id, user_b_id, pair_key, from_match) values (:a, :b, :key, true)"
            + " on conflict (pair_key) do nothing", nativeQuery = true)
    int insertForMatchIfAbsent(@Param("a") Long a, @Param("b") Long b, @Param("key") String pairKey);

    Optional<Conversation> findByPairKey(String pairKey);

    /** {@code me} có thuộc cuộc trò chuyện {@code id} không. Chỉ đếm, không nạp cuộc trò chuyện vào bộ nhớ (để lần nạp có khóa sau đó luôn đọc dữ liệu mới nhất). */
    @Query("select count(c) > 0 from Conversation c where c.id = :id and (c.userAId = :me or c.userBId = :me)")
    boolean isMember(@Param("id") Long id, @Param("me") Long me);

    /**
     * Nạp cuộc trò chuyện KÈM KHÓA GHI (SELECT ... FOR UPDATE): giao dịch khác muốn sửa cùng dòng phải chờ giao dịch này xong. Dùng cho kết bạn,
     * nơi hai người có thể bấm gần như cùng lúc và quyết định phụ thuộc trạng thái hiện tại (xem FriendService). Phải gọi trong giao dịch.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Conversation c where c.id = :id")
    Optional<Conversation> findByIdForUpdate(@Param("id") Long id);

    /**
     * Các cuộc trò chuyện của một người, cái có hoạt động mới nhất lên đầu (chưa có tin nào thì tính theo lúc tạo).
     * Pageable để giới hạn số dòng trả về.
     *
     * ẨN cuộc trò chuyện do ghép cặp tạo (from_match) mà CHƯA có tin nào, chưa kết bạn (NONE) và hai người không còn trong một buổi ghép đang diễn ra:
     * người lạ bấm Next không để lại cuộc trò chuyện rỗng trong danh sách. Cuộc trò chuyện vẫn tồn tại, nhắn được bình thường, và hiện ra khi có tin đầu tiên.
     */
    @Query("select c from Conversation c where (c.userAId = :me or c.userBId = :me)"
            + " and (c.fromMatch = false or c.lastMessageAt is not null or c.friendStatus <> 'NONE'"
            + "      or exists (select 1 from MatchSession s where s.pairKey = c.pairKey and s.status = 'ACTIVE'))"
            + " order by coalesce(c.lastMessageAt, c.createdAt) desc, c.id desc")
    List<Conversation> findOfUser(@Param("me") Long me, Pageable page);

    /** Cập nhật mốc "tin mới nhất", chỉ tiến lên (không bao giờ lùi lại nếu hai tin được ghi gần như đồng thời). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "update conversation set last_message_at = :at"
            + " where id = :id and (last_message_at is null or last_message_at < :at)", nativeQuery = true)
    int touchLastMessage(@Param("id") Long id, @Param("at") Instant at);
}

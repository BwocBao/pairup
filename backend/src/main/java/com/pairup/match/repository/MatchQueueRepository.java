package com.pairup.match.repository;

import com.pairup.match.entity.MatchQueueEntry;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Bảng match_queue: hàng đợi ghép cặp. Việc ghép theo ba bước của đặc tả:
 * (1) vào hàng đợi (một giao dịch riêng, commit ngay), (2) tìm ứng viên (chỉ đọc, KHÔNG khóa), (3) chốt (khóa hai dòng theo mã tăng dần, kiểm lại, tạo buổi, xóa hai dòng).
 */
public interface MatchQueueRepository extends JpaRepository<MatchQueueEntry, Long> {

    /**
     * BƯỚC 1: vào hàng đợi. Đã có dòng của người này thì không làm gì (trả 0): vào hàng đợi hai lần cùng lúc vẫn chỉ có một dòng.
     * {@code topicsCsv} là các mã chủ đề nối bằng dấu phẩy (chuỗi rỗng = không giới hạn chủ đề); đổi sang mảng ngay trong SQL để khỏi phải truyền kiểu mảng.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "INSERT INTO match_queue (user_id, level_group, match_same, match_lower, match_higher, topics, enqueued_at) "
            + "VALUES (:userId, :levelGroup, :same, :lower, :higher, string_to_array(:topicsCsv, ','), :now) "
            + "ON CONFLICT (user_id) DO NOTHING", nativeQuery = true)
    int enqueue(@Param("userId") Long userId, @Param("levelGroup") int levelGroup, @Param("same") boolean same,
                @Param("lower") boolean lower, @Param("higher") boolean higher, @Param("topicsCsv") String topicsCsv,
                @Param("now") Instant now);

    /**
     * Rút một người khỏi hàng đợi và GHI NHẬT KÝ (match_queue_log) trong cùng một câu lệnh: xóa dòng, lấy lại thời điểm họ vào hàng đợi, rồi chèn dòng nhật ký.
     * Một câu duy nhất nên không thể có chuyện đã xóa mà chưa ghi (hoặc ngược lại); hai lệnh rút cùng lúc thì chỉ một lệnh xóa được dòng và chỉ một dòng nhật ký.
     * {@code outcome} là CANCELLED, DISCONNECTED hoặc BANNED (xem {@code MatchQueueService.Exit}); {@code now} lấy cùng đồng hồ với lúc vào hàng đợi
     * (đồng hồ của app) để thời gian chờ không bị lệch. Trả 1 nếu họ đang ở trong hàng đợi, 0 nếu không.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "WITH gone AS (DELETE FROM match_queue WHERE user_id = :userId RETURNING user_id, enqueued_at) "
            + "INSERT INTO match_queue_log (user_id, enqueued_at, left_at, outcome) "
            + "SELECT user_id, enqueued_at, :now, CAST(:outcome AS varchar) FROM gone", nativeQuery = true)
    int dequeue(@Param("userId") Long userId, @Param("outcome") String outcome, @Param("now") Instant now);

    /** Xóa hai người vừa được ghép và ghi nhật ký kết cục MATCHED cho cả hai (cùng cách với {@link #dequeue}). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "WITH gone AS (DELETE FROM match_queue WHERE user_id IN (:a, :b) RETURNING user_id, enqueued_at) "
            + "INSERT INTO match_queue_log (user_id, enqueued_at, left_at, outcome) "
            + "SELECT user_id, enqueued_at, :now, 'MATCHED' FROM gone", nativeQuery = true)
    int dequeueBoth(@Param("a") Long a, @Param("b") Long b, @Param("now") Instant now);

    /**
     * Xóa nhật ký hàng đợi (match_queue_log) của các lượt đã rời TRƯỚC {@code before} (việc dọn định kỳ, xem MatchQueueLogCleanupJob). Trả số dòng đã xóa.
     * Nằm ở repository này vì bảng nhật ký không có entity riêng (chỉ ghi bằng SQL ở {@link #dequeue}, đọc bằng JDBC ở số liệu admin).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "DELETE FROM match_queue_log WHERE left_at < :before", nativeQuery = true)
    int deleteLogsLeftBefore(@Param("before") Instant before);

    Optional<MatchQueueEntry> findByUserId(Long userId);

    boolean existsByUserId(Long userId);

    /**
     * BƯỚC 3: khóa dòng của hai người, THEO MÃ TĂNG DẦN (hai giao dịch cùng chốt một cặp sẽ khóa theo cùng thứ tự nên không bao giờ chờ nhau
     * vô hạn). Ít hơn hai dòng trả về nghĩa là một người đã bị ghép với người khác hoặc đã hủy: bỏ cặp này.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select q from MatchQueueEntry q where q.userId in (:a, :b) order by q.userId")
    List<MatchQueueEntry> lockBoth(@Param("a") Long a, @Param("b") Long b);

    /** Mã những người đang chờ, người chờ lâu nhất trước (thứ tự duyệt của lượt quét ghép). */
    @Query(value = "SELECT user_id FROM match_queue ORDER BY enqueued_at, id", nativeQuery = true)
    List<Long> waitingUserIds();

    /**
     * BƯỚC 2: tìm tối đa 10 ứng viên cho {@code me}. Chỉ đọc, không khóa nên nhiều người tìm cùng lúc không cản nhau; có thể lỗi thời (ứng viên vừa bị ghép
     * với người khác), bước 3 sẽ kiểm lại.
     *
     * Bộ lọc:
     *  - Trình độ HAI CHIỀU: mỗi bên phải nằm trong phạm vi chấp nhận của bên kia (bậc 1, 2, 3 = A, B, C; cùng bậc / thấp hơn / cao hơn).
     *  - Chặn hai chiều. Người đã từng ghép với nhau (pair_key trong match_session) bị loại, trừ khi {@code allowRematch} (công tắc cho máy dev và demo).
     *  - Chủ đề: nếu một bên không chọn chủ đề thì ghép được ngay; hai bên đều có chủ đề thì phải trùng ít nhất một, TRỪ khi một trong hai đã chờ
     *    từ trước {@code relaxBefore} (chờ quá lâu thì nới sang chủ đề bất kỳ để khỏi chờ mãi khi còn ít người).
     *  - Sắp xếp: trùng chủ đề trước, rồi người chờ lâu nhất.
     */
    @Query(value = "SELECT q.user_id FROM match_queue q "
            + "WHERE q.user_id <> :me "
            + "AND CASE WHEN q.level_group = :myGroup THEN CAST(:mySame AS boolean) "
            + "         WHEN q.level_group < :myGroup THEN CAST(:myLower AS boolean) "
            + "         ELSE CAST(:myHigher AS boolean) END "
            + "AND CASE WHEN :myGroup = q.level_group THEN q.match_same "
            + "         WHEN :myGroup < q.level_group THEN q.match_lower "
            + "         ELSE q.match_higher END "
            + "AND NOT EXISTS (SELECT 1 FROM blocked_user b WHERE (b.blocker_id = :me AND b.blocked_id = q.user_id) "
            + "                                              OR (b.blocker_id = q.user_id AND b.blocked_id = :me)) "
            + "AND (CAST(:allowRematch AS boolean) OR NOT EXISTS (SELECT 1 FROM match_session s "
            + "        WHERE s.pair_key = CAST(LEAST(:me, q.user_id) AS text) || ':' || CAST(GREATEST(:me, q.user_id) AS text))) "
            + "AND (cardinality(string_to_array(:myTopicsCsv, ',')) = 0 OR cardinality(q.topics) = 0 "
            + "     OR q.topics && string_to_array(:myTopicsCsv, ',') "
            + "     OR q.enqueued_at <= :relaxBefore OR CAST(:myEnqueuedAt AS timestamptz) <= :relaxBefore) "
            + "ORDER BY (q.topics && string_to_array(:myTopicsCsv, ',')) DESC, q.enqueued_at ASC, q.id ASC "
            + "LIMIT 10", nativeQuery = true)
    List<Long> findCandidates(@Param("me") Long me, @Param("myGroup") int myGroup, @Param("mySame") boolean mySame,
                              @Param("myLower") boolean myLower, @Param("myHigher") boolean myHigher,
                              @Param("myTopicsCsv") String myTopicsCsv, @Param("myEnqueuedAt") Instant myEnqueuedAt,
                              @Param("relaxBefore") Instant relaxBefore, @Param("allowRematch") boolean allowRematch);
}

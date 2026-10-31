package com.pairup.match.repository;

import com.pairup.match.entity.MatchSession;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Bảng match_session. Kết thúc buổi là MỘT câu UPDATE có điều kiện "chỉ khi còn ACTIVE" và trả số dòng đổi: đúng một bên thắng khi cả hai cùng bấm
 * kết thúc, hoặc một bên bấm Next đúng lúc bên kia rớt mạng; chỉ người thắng mới ghi phút luyện và gửi sự kiện.
 * Giờ ({@code now}) do code truyền vào, không dùng now() của PostgreSQL, để cả vòng đời dùng một đồng hồ.
 */
public interface MatchSessionRepository extends JpaRepository<MatchSession, UUID> {

    /** Tạo buổi đang diễn ra. {@code topic} có thể null (hai người không có chủ đề chung). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "INSERT INTO match_session (id, user_a_id, user_b_id, pair_key, topic, status, started_at) "
            + "VALUES (:id, :a, :b, :pairKey, CAST(:topic AS varchar), 'ACTIVE', :now)", nativeQuery = true)
    int insertActive(@Param("id") UUID id, @Param("a") Long a, @Param("b") Long b, @Param("pairKey") String pairKey,
                     @Param("topic") String topic, @Param("now") Instant now);

    /** Kết thúc buổi nếu còn ACTIVE. Trả 1 nếu mình là người kết thúc nó, 0 nếu đã có người kết thúc trước. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE match_session SET status = 'ENDED', end_reason = :reason, ended_at = :now "
            + "WHERE id = :id AND status = 'ACTIVE'", nativeQuery = true)
    int end(@Param("id") UUID id, @Param("reason") String reason, @Param("now") Instant now);

    /** Buổi đang diễn ra của một người (tối đa một, nhờ khóa người dùng khi tạo). */
    @Query("select s from MatchSession s where s.status = 'ACTIVE' and (s.userAId = :userId or s.userBId = :userId)")
    Optional<MatchSession> findActiveOf(@Param("userId") Long userId);

    @Query("select count(s) > 0 from MatchSession s where s.status = 'ACTIVE' and (s.userAId = :userId or s.userBId = :userId)")
    boolean existsActiveOf(@Param("userId") Long userId);

    /** Mọi buổi đang diễn ra (lượt quét tìm người rớt mạng). */
    @Query("select s from MatchSession s where s.status = 'ACTIVE'")
    List<MatchSession> findAllActive();
}

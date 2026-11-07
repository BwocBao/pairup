package com.pairup.call.repository;

import com.pairup.call.entity.CallSession;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Bảng call_session: phòng gọi trên SDK của một cuộc gọi đã được nhận. */
public interface CallSessionRepository extends JpaRepository<CallSession, UUID> {

    /** Phòng của một cuộc gọi (có sau khi cuộc gọi được nhận). */
    Optional<CallSession> findByDirectCallId(UUID directCallId);

    /** Tạo phòng cho cuộc gọi vừa được nhận. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "INSERT INTO call_session (id, kind, direct_call_id, sdk_channel, started_at) "
            + "VALUES (:id, 'DIRECT', :directCallId, :channel, :now)", nativeQuery = true)
    int open(@Param("id") UUID id, @Param("directCallId") UUID directCallId, @Param("channel") String channel, @Param("now") Instant now);

    /** Phòng của một buổi ghép ngẫu nhiên. */
    Optional<CallSession> findByMatchSessionId(UUID matchSessionId);

    /** Tạo phòng (kind RANDOM) cho buổi ghép ngẫu nhiên vừa được tạo. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "INSERT INTO call_session (id, kind, match_session_id, sdk_channel, started_at) "
            + "VALUES (:id, 'RANDOM', :matchSessionId, :channel, :now)", nativeQuery = true)
    int openForMatch(@Param("id") UUID id, @Param("matchSessionId") UUID matchSessionId, @Param("channel") String channel, @Param("now") Instant now);

    /** Đóng phòng của buổi ghép ngẫu nhiên khi buổi kết thúc, ghi thời lượng. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE call_session SET ended_at = :now, duration_seconds = :seconds WHERE match_session_id = :matchSessionId", nativeQuery = true)
    int closeForMatch(@Param("matchSessionId") UUID matchSessionId, @Param("now") Instant now, @Param("seconds") int seconds);

    /**
     * Ghi mic / camera của NGƯỜI A (user_a_id) của buổi ghép. Tham số null thì giữ giá trị cũ của cột đó (báo từng phần).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE call_session SET a_mic = COALESCE(CAST(:mic AS boolean), a_mic), a_cam = COALESCE(CAST(:cam AS boolean), a_cam) "
            + "WHERE match_session_id = :matchSessionId", nativeQuery = true)
    int updateMediaOfA(@Param("matchSessionId") UUID matchSessionId, @Param("mic") Boolean mic, @Param("cam") Boolean cam);

    /** Như {@link #updateMediaOfA} cho NGƯỜI B (user_b_id). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE call_session SET b_mic = COALESCE(CAST(:mic AS boolean), b_mic), b_cam = COALESCE(CAST(:cam AS boolean), b_cam) "
            + "WHERE match_session_id = :matchSessionId", nativeQuery = true)
    int updateMediaOfB(@Param("matchSessionId") UUID matchSessionId, @Param("mic") Boolean mic, @Param("cam") Boolean cam);

    /**
     * Ghi mic / camera của NGƯỜI GỌI trong phòng của cuộc gọi bạn bè (dùng chung cột a_mic, a_cam với buổi ghép: a là người gọi). Tham số null thì giữ giá trị cũ (báo từng phần).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE call_session SET a_mic = COALESCE(CAST(:mic AS boolean), a_mic), a_cam = COALESCE(CAST(:cam AS boolean), a_cam) "
            + "WHERE direct_call_id = :directCallId", nativeQuery = true)
    int updateMediaOfCaller(@Param("directCallId") UUID directCallId, @Param("mic") Boolean mic, @Param("cam") Boolean cam);

    /** Như {@link #updateMediaOfCaller} cho NGƯỜI ĐƯỢC GỌI (cột b_mic, b_cam). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE call_session SET b_mic = COALESCE(CAST(:mic AS boolean), b_mic), b_cam = COALESCE(CAST(:cam AS boolean), b_cam) "
            + "WHERE direct_call_id = :directCallId", nativeQuery = true)
    int updateMediaOfCallee(@Param("directCallId") UUID directCallId, @Param("mic") Boolean mic, @Param("cam") Boolean cam);

    /** Đóng phòng khi cuộc gọi kết thúc, ghi thời lượng. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE call_session SET ended_at = :now, duration_seconds = :seconds WHERE direct_call_id = :directCallId", nativeQuery = true)
    int close(@Param("directCallId") UUID directCallId, @Param("now") Instant now, @Param("seconds") int seconds);
}

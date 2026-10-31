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

    /** Đóng phòng khi cuộc gọi kết thúc, ghi thời lượng. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE call_session SET ended_at = :now, duration_seconds = :seconds WHERE direct_call_id = :directCallId", nativeQuery = true)
    int close(@Param("directCallId") UUID directCallId, @Param("now") Instant now, @Param("seconds") int seconds);
}

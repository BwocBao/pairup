package com.pairup.progress.repository;

import com.pairup.progress.entity.PracticeLog;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Nhật ký các buổi luyện đã kết thúc (bảng practice_log). */
public interface PracticeLogRepository extends JpaRepository<PracticeLog, Long> {

    /**
     * Thêm một buổi luyện nếu CHƯA có buổi cùng (người dùng, source_ref). Trả 1 nếu vừa thêm, 0 nếu đã có từ trước
     * (ghi lại cùng một buổi hai lần là vô hại, không cộng phút hai lần).
     */
    @Modifying(flushAutomatically = true)
    @Query(value = "INSERT INTO practice_log (user_id, activity_date, kind, topic, peer_id, duration_seconds, started_at, ended_at, source_ref) "
            + "VALUES (:userId, :day, :kind, CAST(:topic AS varchar), CAST(:peerId AS bigint), :seconds, :startedAt, :endedAt, :sourceRef) "
            + "ON CONFLICT (user_id, source_ref) DO NOTHING", nativeQuery = true)
    int insertIfAbsent(@Param("userId") Long userId, @Param("day") LocalDate day, @Param("kind") String kind,
                       @Param("topic") String topic, @Param("peerId") Long peerId, @Param("seconds") int durationSeconds,
                       @Param("startedAt") Instant startedAt, @Param("endedAt") Instant endedAt,
                       @Param("sourceRef") String sourceRef);

    /** Các buổi luyện của một ngày, mới nhất trước, tối đa 50 (một ngày thực tế không thể nhiều hơn). */
    List<PracticeLog> findTop50ByUserIdAndActivityDateOrderByStartedAtDesc(Long userId, LocalDate day);

    @Modifying(flushAutomatically = true)
    @Query(value = "DELETE FROM practice_log WHERE user_id = :userId", nativeQuery = true)
    int deleteAllOf(@Param("userId") Long userId);
}

package com.pairup.progress.repository;

import com.pairup.progress.entity.LevelHistory;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Bảng level_history: hành trình trình độ của từng người. */
public interface LevelHistoryRepository extends JpaRepository<LevelHistory, Long> {

    /** Toàn bộ hành trình của một người, CŨ NHẤT TRƯỚC (đọc từ trái sang phải: A2, B1, B2). */
    List<LevelHistory> findByUserIdOrderByIdAsc(Long userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from LevelHistory h where h.userId = :userId")
    int deleteAllOf(@Param("userId") Long userId);
}

package com.pairup.progress.repository;

import com.pairup.progress.entity.DailyActivity;
import com.pairup.progress.entity.DailyActivityId;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Bảng daily_activity. Mọi thay đổi là MỘT câu SQL nguyên tử, không "đọc rồi ghi lại": hai buổi luyện kết thúc cùng lúc
 * vẫn cộng đủ cả hai (câu UPDATE khóa dòng, câu sau chờ câu trước rồi cộng tiếp lên giá trị mới).
 */
public interface DailyActivityRepository extends JpaRepository<DailyActivity, DailyActivityId> {

    Optional<DailyActivity> findByUserIdAndActivityDate(Long userId, LocalDate day);

    /**
     * Mở dòng của ngày với mục tiêu HIỆN TẠI của người dùng (nếu dòng đã có thì giữ nguyên, không đổi mục tiêu đã khóa).
     * Trả 1 nếu vừa tạo, 0 nếu đã có.
     */
    @Modifying(flushAutomatically = true)
    @Query(value = "INSERT INTO daily_activity (user_id, activity_date, goal_minutes) "
            + "SELECT u.id, :day, u.daily_goal_minutes FROM users u WHERE u.id = :userId "
            + "ON CONFLICT (user_id, activity_date) DO NOTHING", nativeQuery = true)
    int openDay(@Param("userId") Long userId, @Param("day") LocalDate day);

    /** Mở dòng của ngày với một mục tiêu CHỈ ĐỊNH (dùng để khóa mục tiêu cũ ngay trước khi người dùng đổi mục tiêu). */
    @Modifying(flushAutomatically = true)
    @Query(value = "INSERT INTO daily_activity (user_id, activity_date, goal_minutes) VALUES (:userId, :day, :goal) "
            + "ON CONFLICT (user_id, activity_date) DO NOTHING", nativeQuery = true)
    int openDayWithGoal(@Param("userId") Long userId, @Param("day") LocalDate day, @Param("goal") int goalMinutes);

    /** Cộng thêm một buổi luyện vào dòng của ngày (dòng phải có sẵn, xem openDay). */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE daily_activity SET "
            + "seconds_ai = seconds_ai + :ai, seconds_human = seconds_human + :human, "
            + "sessions_ai = sessions_ai + :sessionsAi, sessions_human = sessions_human + :sessionsHuman "
            + "WHERE user_id = :userId AND activity_date = :day", nativeQuery = true)
    int addSeconds(@Param("userId") Long userId, @Param("day") LocalDate day,
                   @Param("ai") int secondsAi, @Param("human") int secondsHuman,
                   @Param("sessionsAi") int sessionsAi, @Param("sessionsHuman") int sessionsHuman);

    /**
     * Đánh dấu đã đạt mục tiêu nếu tổng giây đã đủ và trước đó chưa đánh dấu. Trả 1 ĐÚNG MỘT LẦN trong ngày (lúc vừa đủ),
     * các lần sau trả 0. Chính con số này quyết định có tăng chuỗi hay không, nên chuỗi không bao giờ tăng hai lần một ngày.
     */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE daily_activity SET goal_reached = TRUE "
            + "WHERE user_id = :userId AND activity_date = :day AND goal_reached = FALSE "
            + "AND (seconds_ai + seconds_human) >= goal_minutes * 60", nativeQuery = true)
    int markReached(@Param("userId") Long userId, @Param("day") LocalDate day);

    @Modifying(flushAutomatically = true)
    @Query(value = "DELETE FROM daily_activity WHERE user_id = :userId", nativeQuery = true)
    int deleteAllOf(@Param("userId") Long userId);
}

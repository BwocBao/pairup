package com.pairup.progress.repository;

import com.pairup.progress.entity.DailyActivity;
import com.pairup.progress.entity.DailyActivityId;
import java.time.LocalDate;
import java.util.List;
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

    /** Các ngày có luyện của một người trong khoảng [from, to], cũ nhất trước (cho biểu đồ ở màn Tiến bộ). */
    List<DailyActivity> findByUserIdAndActivityDateBetweenOrderByActivityDate(Long userId, LocalDate from, LocalDate to);

    /** Tổng số giây nói với AI và với người từ ngày {@code from} đến nay (một dòng kết quả, 0 nếu chưa luyện). */
    interface SecondsSum {
        long getAi();

        long getHuman();
    }

    @Query("select coalesce(sum(d.secondsAi), 0) as ai, coalesce(sum(d.secondsHuman), 0) as human "
            + "from DailyActivity d where d.userId = :userId and d.activityDate >= :from")
    SecondsSum sumSecondsSince(@Param("userId") Long userId, @Param("from") LocalDate from);

    /**
     * Tổng số giây từ ngày {@code from}, MỖI NGÀY chỉ tính tối đa {@code capSeconds} (chống gian lận: thời gian nói do app báo, server giới hạn).
     * Dùng cho điều kiện "số phút nói tích lũy" khi lên trình độ.
     */
    @Query("select coalesce(sum(least(d.secondsAi + d.secondsHuman, :capSeconds)), 0) "
            + "from DailyActivity d where d.userId = :userId and d.activityDate >= :from")
    long sumCappedSecondsSince(@Param("userId") Long userId, @Param("from") LocalDate from, @Param("capSeconds") int capSeconds);

    /** Các ngày ĐÃ đạt mục tiêu từ ngày {@code from}, cũ nhất trước (để tìm chuỗi ngày liên tiếp dài nhất). */
    @Query("select d.activityDate from DailyActivity d "
            + "where d.userId = :userId and d.goalReached = true and d.activityDate >= :from order by d.activityDate")
    List<LocalDate> goalReachedDatesSince(@Param("userId") Long userId, @Param("from") LocalDate from);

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

package com.pairup.progress.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Tổng hợp một ngày của một người (bảng daily_activity, V7__daily_goal.sql). CHỈ ĐỌC từ Java: mọi thay đổi đi qua các câu SQL
 * nguyên tử trong DailyActivityRepository (cộng dồn kiểu "cộng vào giá trị hiện có", an toàn khi hai buổi kết thúc cùng lúc).
 */
@Entity
@Table(name = "daily_activity")
@IdClass(DailyActivityId.class)
@Getter
@NoArgsConstructor
public class DailyActivity {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Id
    @Column(name = "activity_date")
    private LocalDate activityDate;

    /** Mục tiêu (phút) ĐÃ KHÓA cho ngày này, không đổi dù người dùng sửa mục tiêu giữa ngày. */
    @Column(name = "goal_minutes", nullable = false)
    private int goalMinutes;

    @Column(name = "seconds_ai", nullable = false)
    private int secondsAi;

    @Column(name = "seconds_human", nullable = false)
    private int secondsHuman;

    @Column(name = "sessions_ai", nullable = false)
    private int sessionsAi;

    @Column(name = "sessions_human", nullable = false)
    private int sessionsHuman;

    @Column(name = "goal_reached", nullable = false)
    private boolean goalReached;

    public long totalSeconds() {
        return (long) secondsAi + secondsHuman;
    }
}

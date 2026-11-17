package com.pairup.progress.service;

import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Quy tắc lên trình độ kế tiếp. Các con số là đề xuất khởi đầu trong đặc tả (Module 6), nằm trong cấu hình để chỉnh được sau khi thử với người dùng thật
 * (pairup.level.*). Mỗi lần chỉ nâng MỘT mức; người dùng không tự đổi và không bị hạ.
 *
 * Ba điều kiện, tính từ lần đổi trình độ gần nhất (hoặc từ lúc đăng ký):
 *  1. Số phút nói tích lũy (với người và với AI) đạt ngưỡng của mức kế tiếp. Mỗi ngày chỉ tính tối đa {@code dailyCapMinutes} phút (chống gian lận bằng cách ngồi nói cả ngày).
 *  2. Chuỗi ngày đạt mục tiêu dài nhất trong giai đoạn đó có ít nhất {@code streakDays} ngày liên tiếp.
 *  3. Điểm trung bình do AI chấm của {@code scoreSessions} buổi AI gần nhất (có điểm và tính cho trình độ) đạt {@code scoreRequired}; phải có đủ ngần ấy buổi.
 * Ngoài ba điều kiện: giữa hai lần nâng cách nhau ít nhất {@code minDaysBetween} ngày.
 */
@Component
public class LevelRules {

    /** Các mức theo thứ tự đi lên. */
    public static final List<String> LEVELS = List.of("A1", "A2", "B1", "B2", "C1", "C2");

    private final int[] upMinutes;
    private final int streakDays;
    private final int scoreRequired;
    private final int scoreSessions;
    private final int minDaysBetween;
    private final int dailyCapMinutes;

    /**
     * @param upMinutes số phút cần để LÊN từng mức, theo thứ tự lên A2, B1, B2, C1, C2 (năm số, cách nhau dấu phẩy)
     */
    public LevelRules(@Value("${pairup.level.up-minutes:150,300,450,600,800}") int[] upMinutes,
                      @Value("${pairup.level.streak-days:7}") int streakDays,
                      @Value("${pairup.level.score:80}") int scoreRequired,
                      @Value("${pairup.level.score-sessions:10}") int scoreSessions,
                      @Value("${pairup.level.min-days-between:14}") int minDaysBetween,
                      @Value("${pairup.level.daily-cap-minutes:60}") int dailyCapMinutes) {
        if (upMinutes.length != LEVELS.size() - 1) {
            throw new IllegalStateException("pairup.level.up-minutes phải có " + (LEVELS.size() - 1) + " số (lên A2, B1, B2, C1, C2)");
        }
        this.upMinutes = upMinutes.clone();
        this.streakDays = streakDays;
        this.scoreRequired = scoreRequired;
        this.scoreSessions = Math.max(1, scoreSessions);
        this.minDaysBetween = Math.max(0, minDaysBetween);
        this.dailyCapMinutes = dailyCapMinutes;
    }

    /** Mức kế tiếp của {@code level}; rỗng nếu đã ở mức cao nhất (C2) hoặc mức không hợp lệ. */
    public Optional<String> next(String level) {
        int i = LEVELS.indexOf(level);
        return i < 0 || i == LEVELS.size() - 1 ? Optional.empty() : Optional.of(LEVELS.get(i + 1));
    }

    /** Số phút nói tích lũy cần để lên {@code nextLevel} (A2, B1, B2, C1 hoặc C2). */
    public int minutesToReach(String nextLevel) {
        return upMinutes[LEVELS.indexOf(nextLevel) - 1];
    }

    public int streakDays() {
        return streakDays;
    }

    public int scoreRequired() {
        return scoreRequired;
    }

    /** Số buổi AI gần nhất dùng để tính điểm trung bình, cũng là số buổi tối thiểu phải có. */
    public int scoreSessions() {
        return scoreSessions;
    }

    /** Số ngày tối thiểu giữa hai lần nâng trình độ. */
    public int minDaysBetween() {
        return minDaysBetween;
    }

    public int dailyCapMinutes() {
        return dailyCapMinutes;
    }
}

package com.pairup.progress.service;

import com.pairup.progress.repository.DailyActivityRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Tính ba điều kiện lên trình độ kế tiếp từ dữ liệu đã lưu, kể từ mốc {@code since} (lần đổi trình độ gần nhất, hoặc lúc đăng ký).
 * Dùng chung cho màn Tiến bộ ({@link ProgressService}, chỉ để hiển thị) và cơ chế tự nâng ({@link LevelUpService}, để quyết định),
 * nên con số người dùng thấy và con số hệ thống dùng để nâng KHÔNG BAO GIỜ lệch nhau.
 *
 * 1. Số phút nói: cộng từng ngày, mỗi ngày tối đa {@code dailyCapMinutes} phút.
 * 2. Chuỗi ngày: đoạn ngày liên tiếp ĐÃ đạt mục tiêu dài nhất.
 * 3. Điểm AI: các buổi có điểm (ai_feedback OK) và {@code counts_for_level} (chủ đề ngang hoặc khó hơn trình độ lúc bắt đầu), bắt đầu từ mốc {@code since},
 *    lấy {@code scoreSessions} buổi gần nhất. Buổi bị người dùng xóa mềm VẪN được tính (xóa buổi không được dùng để "làm lại" điểm).
 */
@Component
public class LevelProgressCalculator {

    private final DailyActivityRepository days;
    private final NamedParameterJdbcTemplate jdbc;
    private final GoalCalendar calendar;
    private final LevelRules rules;

    public LevelProgressCalculator(DailyActivityRepository days, NamedParameterJdbcTemplate jdbc, GoalCalendar calendar, LevelRules rules) {
        this.days = days;
        this.jdbc = jdbc;
        this.calendar = calendar;
        this.rules = rules;
    }

    /**
     * Kết quả đo. {@code scoreCount} là số buổi có điểm đã lấy (tối đa {@code scoreSessions}), {@code scoreSum} là tổng điểm của chúng
     * (giữ tổng nguyên thay vì trung bình thực để so sánh "trung bình đạt 80" chính xác, không dính sai số số thực).
     */
    public record Snapshot(int minutesDone, int longestStreak, int scoreCount, int scoreSum) {

        /** Điểm trung bình các buổi đã lấy; 0 khi chưa có buổi nào. */
        public double averageScore() {
            return scoreCount == 0 ? 0 : scoreSum / (double) scoreCount;
        }

        /** Đủ cả ba điều kiện để lên {@code nextLevel}. Điểm: đủ số buổi VÀ trung bình đạt ngưỡng (so bằng tổng: tổng >= ngưỡng x số buổi). */
        public boolean meetsAll(LevelRules rules, String nextLevel) {
            return minutesDone >= rules.minutesToReach(nextLevel)
                    && longestStreak >= rules.streakDays()
                    && scoreCount >= rules.scoreSessions()
                    && scoreSum >= (long) rules.scoreRequired() * scoreCount;
        }
    }

    public Snapshot of(Long userId, Instant since) {
        LocalDate sinceDay = calendar.dayOf(since);
        long cappedSeconds = days.sumCappedSecondsSince(userId, sinceDay, rules.dailyCapMinutes() * 60);
        int minutes = (int) Math.min(Integer.MAX_VALUE, cappedSeconds / 60);
        int streak = ProgressService.longestRun(days.goalReachedDatesSince(userId, sinceDay));
        List<Integer> scores = jdbc.queryForList("""
                SELECT f.score_total FROM ai_feedback f JOIN ai_session s ON s.id = f.session_id
                 WHERE s.user_id = :me AND s.counts_for_level AND f.status = 'OK' AND f.score_total IS NOT NULL AND s.started_at >= :since
                 ORDER BY s.started_at DESC LIMIT :n""",
                new MapSqlParameterSource("me", userId).addValue("since", Timestamp.from(since)).addValue("n", rules.scoreSessions()), Integer.class);
        return new Snapshot(minutes, streak, scores.size(), scores.stream().mapToInt(Integer::intValue).sum());
    }
}

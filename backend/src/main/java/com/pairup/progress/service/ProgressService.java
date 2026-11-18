package com.pairup.progress.service;

import com.pairup.common.error.ApiException;
import com.pairup.progress.dto.LevelConditionResponse;
import com.pairup.progress.dto.LevelProgressResponse;
import com.pairup.progress.dto.ProgressDayResponse;
import com.pairup.progress.dto.ProgressResponse;
import com.pairup.progress.dto.ProgressTodayResponse;
import com.pairup.progress.dto.ProgressTotalsResponse;
import com.pairup.progress.dto.StreakResponse;
import com.pairup.progress.entity.DailyActivity;
import com.pairup.progress.repository.DailyActivityRepository;
import com.pairup.user.entity.User;
import com.pairup.user.repository.UserRepository;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MÀN TIẾN BỘ: chuỗi ngày, mục tiêu hôm nay, tổng thời gian nói theo tuần/tháng/tất cả, biểu đồ và tiến độ lên trình độ kế tiếp.
 * Mọi số liệu đọc từ bảng daily_activity (cộng dồn khi mỗi buổi luyện kết thúc, xem PracticeService) và từ hồ sơ; không tính lại từ từng buổi.
 *
 * "Kỹ năng so với tuần trước" (ngữ pháp, từ vựng, lưu loát, phát âm): điểm thành phần trung bình của các buổi luyện với gia sư AI có điểm, tuần này so với tuần trước
 * (xem {@link SkillProgressCalculator}); đọc từ ai_feedback, không phải từ daily_activity.
 */
@Service
public class ProgressService {

    /** Biểu đồ mặc định 7 ngày; tối đa 90 để câu trả lời không phình ra. */
    public static final int DEFAULT_CHART_DAYS = 7;
    public static final int MAX_CHART_DAYS = 90;
    /** Mốc "từ trước đến nay": trước ngày PairUp có thể có dữ liệu. */
    private static final LocalDate EPOCH = LocalDate.of(2000, 1, 1);

    private final UserRepository users;
    private final DailyActivityRepository days;
    private final GoalService goals;
    private final GoalCalendar calendar;
    private final LevelRules rules;
    private final LevelProgressCalculator levelCalculator;
    private final SkillProgressCalculator skillCalculator;

    public ProgressService(UserRepository users, DailyActivityRepository days, GoalService goals, GoalCalendar calendar, LevelRules rules,
                           LevelProgressCalculator levelCalculator, SkillProgressCalculator skillCalculator) {
        this.users = users;
        this.days = days;
        this.goals = goals;
        this.calendar = calendar;
        this.rules = rules;
        this.levelCalculator = levelCalculator;
        this.skillCalculator = skillCalculator;
    }

    /**
     * Các bước:
     * 1. "Hôm nay" theo giờ Việt Nam. Mục tiêu hôm nay và chuỗi ngày tính giống `GET /api/goals/today` (dùng chung GoalService).
     * 2. Tổng thời gian: tuần này (từ thứ Hai), tháng này (từ mùng 1), tất cả, mỗi cái MỘT câu truy vấn cộng dồn trên daily_activity.
     * 3. Biểu đồ: {@code chartDays} ngày kết thúc ở hôm nay, ngày không luyện điền 0 để app vẽ đủ cột.
     * 4. Tiến độ lên trình độ: xem {@link #levelProgress}.
     * 5. Kỹ năng so với tuần trước và kỹ năng trung bình (hồ sơ): xem {@link SkillProgressCalculator}.
     */
    @Transactional(readOnly = true)
    public ProgressResponse progress(Long userId, int chartDays) {
        if (chartDays < 1 || chartDays > MAX_CHART_DAYS) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "days từ 1 đến " + MAX_CHART_DAYS);
        }
        User user = users.findById(userId).orElseThrow(() ->
                new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Tài khoản không tồn tại"));
        LocalDate today = calendar.today();

        Optional<DailyActivity> row = days.findByUserIdAndActivityDate(userId, today);
        int goalMinutes = row.map(DailyActivity::getGoalMinutes).orElse(user.getDailyGoalMinutes());
        long doneSeconds = row.map(DailyActivity::totalSeconds).orElse(0L);
        boolean achieved = row.map(DailyActivity::isGoalReached).orElse(false);
        StreakResponse streak = goals.streakOf(user, today, achieved);
        ProgressTodayResponse todayDto = new ProgressTodayResponse(today, GoalService.stateOf(achieved, doneSeconds), goalMinutes, doneSeconds);

        DailyActivityRepository.SecondsSum week = days.sumSecondsSince(userId, today.with(DayOfWeek.MONDAY));
        DailyActivityRepository.SecondsSum month = days.sumSecondsSince(userId, today.withDayOfMonth(1));
        DailyActivityRepository.SecondsSum all = days.sumSecondsSince(userId, EPOCH);
        ProgressTotalsResponse totals = new ProgressTotalsResponse(week.getAi() + week.getHuman(), month.getAi() + month.getHuman(),
                all.getAi() + all.getHuman(), all.getAi(), all.getHuman());

        return new ProgressResponse(streak, todayDto, totals, chart(userId, today, chartDays), levelProgress(user), skillCalculator.of(userId, today),
                skillCalculator.averageOf(userId));
    }

    /** Biểu đồ {@code count} ngày kết thúc ở {@code today}, cũ nhất trước, mỗi ngày một cột (ngày không có dòng thì 0 giây). */
    private List<ProgressDayResponse> chart(Long userId, LocalDate today, int count) {
        LocalDate from = today.minusDays(count - 1L);
        Map<LocalDate, DailyActivity> byDay = new HashMap<>();
        for (DailyActivity d : days.findByUserIdAndActivityDateBetweenOrderByActivityDate(userId, from, today)) {
            byDay.put(d.getActivityDate(), d);
        }
        List<ProgressDayResponse> out = new ArrayList<>(count);
        for (LocalDate day = from; !day.isAfter(today); day = day.plusDays(1)) {
            DailyActivity d = byDay.get(day);
            out.add(d == null ? new ProgressDayResponse(day, 0, 0, false)
                    : new ProgressDayResponse(day, d.getSecondsAi(), d.getSecondsHuman(), d.isGoalReached()));
        }
        return out;
    }

    /**
     * TIẾN ĐỘ LÊN TRÌNH ĐỘ KẾ TIẾP (các con số ngưỡng nằm ở {@link LevelRules}; cách đo nằm ở {@link LevelProgressCalculator}, dùng CHUNG với cơ chế tự nâng
     * nên số người dùng thấy đúng bằng số hệ thống dùng để nâng). Tính từ lần đổi trình độ gần nhất:
     * - Điều kiện 1, số phút nói tích lũy: mỗi ngày tối đa dailyCapMinutes phút.
     * - Điều kiện 2, chuỗi ngày: đoạn ngày liên tiếp đạt mục tiêu dài nhất.
     * - Điều kiện 3, điểm AI: trung bình các buổi AI gần nhất có điểm và tính cho trình độ. Mức hoàn thành = (trung bình / ngưỡng) x (số buổi đã có / số buổi cần),
     *   mỗi tỷ lệ tối đa 1, nên chưa đủ số buổi thì chưa thể đầy dù điểm cao. {@code scoreSessions} cho biết đã có mấy buổi trên số cần.
     * Tiến độ chung = trung bình mức hoàn thành của ba điều kiện (mỗi điều kiện tối đa 100%). {@code nextEligibleAt} = sớm nhất được nâng (cách lần đổi trình độ gần nhất
     * đủ số ngày tối thiểu), để app giải thích khi đã đủ ba điều kiện mà chưa được nâng.
     * Đã ở C2 thì không còn mức kế tiếp: tiến độ 100 và các điều kiện là null.
     */
    private LevelProgressResponse levelProgress(User user) {
        Optional<String> next = rules.next(user.getLevel());
        if (next.isEmpty()) {
            return new LevelProgressResponse(user.getLevel(), null, user.getLevelChangedAt(), 100, null, null, null, null, null);
        }
        LevelProgressCalculator.Snapshot s = levelCalculator.of(user.getId(), user.getLevelChangedAt());

        LevelConditionResponse minutes = condition(rules.minutesToReach(next.get()), s.minutesDone(), true);
        LevelConditionResponse streak = condition(rules.streakDays(), s.longestStreak(), true);

        int averageScore = (int) Math.round(s.averageScore());
        double scoreRatio = Math.min(1.0, s.averageScore() / Math.max(1, rules.scoreRequired()));
        double sessionRatio = Math.min(1.0, s.scoreCount() / (double) rules.scoreSessions());
        int scorePercent = (int) Math.round(scoreRatio * sessionRatio * 100);
        LevelConditionResponse score = new LevelConditionResponse(rules.scoreRequired(), averageScore, scorePercent, true);
        LevelConditionResponse scoreSessions = condition(rules.scoreSessions(), s.scoreCount(), true);

        int percent = (int) Math.round((minutes.percent() + streak.percent() + score.percent()) / 3.0);
        Instant nextEligibleAt = user.getLevelChangedAt().plus(Duration.ofDays(rules.minDaysBetween()));
        return new LevelProgressResponse(user.getLevel(), next.get(), user.getLevelChangedAt(), percent, minutes, streak, score, scoreSessions, nextEligibleAt);
    }

    private static LevelConditionResponse condition(int required, int current, boolean available) {
        int percent = required <= 0 ? 100 : (int) Math.min(100, Math.max(0, current * 100L / required));
        return new LevelConditionResponse(required, current, percent, available);
    }

    /** Độ dài đoạn ngày liên tiếp dài nhất trong danh sách ngày đã sắp tăng dần, không trùng (0 nếu rỗng). */
    static int longestRun(List<LocalDate> sortedDays) {
        int best = 0;
        int run = 0;
        LocalDate previous = null;
        for (LocalDate day : sortedDays) {
            run = previous != null && day.equals(previous.plusDays(1)) ? run + 1 : 1;
            best = Math.max(best, run);
            previous = day;
        }
        return best;
    }
}

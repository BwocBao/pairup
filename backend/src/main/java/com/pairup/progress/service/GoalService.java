package com.pairup.progress.service;

import com.pairup.common.error.ApiException;
import com.pairup.presence.PresenceService;
import com.pairup.progress.dto.GoalTodayResponse;
import com.pairup.progress.dto.PracticePeerResponse;
import com.pairup.progress.dto.PracticeSessionResponse;
import com.pairup.progress.dto.StreakResponse;
import com.pairup.progress.entity.DailyActivity;
import com.pairup.progress.entity.PracticeLog;
import com.pairup.progress.repository.DailyActivityRepository;
import com.pairup.progress.repository.PracticeLogRepository;
import com.pairup.user.entity.User;
import com.pairup.user.repository.UserRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Đọc "Mục tiêu hôm nay" và khóa mục tiêu của ngày. Việc ghi nhận buổi luyện nằm ở {@link PracticeService}. */
@Service
public class GoalService {

    public static final String NOT_STARTED = "NOT_STARTED";
    public static final String IN_PROGRESS = "IN_PROGRESS";
    public static final String ACHIEVED = "ACHIEVED";

    private final UserRepository users;
    private final DailyActivityRepository days;
    private final PracticeLogRepository logs;
    private final GoalCalendar calendar;

    private final PresenceService presence;

    public GoalService(UserRepository users, DailyActivityRepository days, PracticeLogRepository logs, GoalCalendar calendar, PresenceService presence) {
        this.users = users;
        this.days = days;
        this.logs = logs;
        this.calendar = calendar;
        this.presence = presence;
    }

    /**
     * MỤC TIÊU HÔM NAY của một người. Các bước:
     * 1. "Hôm nay" theo giờ Việt Nam. Lấy dòng tổng hợp của hôm nay (nếu chưa luyện thì chưa có dòng, dùng mục tiêu hiện tại của người dùng).
     * 2. Trạng thái: chưa có giây nào là NOT_STARTED; đã đạt mục tiêu là ACHIEVED; còn lại IN_PROGRESS.
     * 3. Chuỗi: chỉ còn sống nếu ngày gần nhất đạt mục tiêu là hôm nay hoặc hôm qua; cũ hơn thì đã đứt (hiện 0) mà không cần việc chạy
     *    lúc nửa đêm. atRisk = chuỗi đang sống nhưng hôm nay chưa đạt.
     * 4. Danh sách buổi luyện hôm nay (mới nhất trước), kèm tên và ảnh của người cùng luyện lấy bằng MỘT truy vấn.
     */
    @Transactional(readOnly = true)
    public GoalTodayResponse today(Long userId) {
        User user = users.findById(userId).orElseThrow(() ->
                new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Tài khoản không tồn tại"));
        LocalDate today = calendar.today();
        Optional<DailyActivity> row = days.findByUserIdAndActivityDate(userId, today);

        int goalMinutes = row.map(DailyActivity::getGoalMinutes).orElse(user.getDailyGoalMinutes());
        long doneSeconds = row.map(DailyActivity::totalSeconds).orElse(0L);
        boolean achieved = row.map(DailyActivity::isGoalReached).orElse(false);
        String state = stateOf(achieved, doneSeconds);
        StreakResponse streak = streakOf(user, today, achieved);

        return new GoalTodayResponse(today, state, goalMinutes, doneSeconds, streak, sessionsOf(userId, today), presence.onlineFriendCount(userId));
    }

    /** Trạng thái hôm nay: đã đạt là ACHIEVED, chưa có giây nào là NOT_STARTED, còn lại IN_PROGRESS. Dùng chung với màn Tiến bộ (ProgressService). */
    public static String stateOf(boolean achieved, long doneSeconds) {
        return achieved ? ACHIEVED : doneSeconds > 0 ? IN_PROGRESS : NOT_STARTED;
    }

    /**
     * Chuỗi ngày của một người tại ngày {@code today}. Chuỗi chỉ còn sống nếu ngày gần nhất đạt mục tiêu là hôm nay hoặc hôm qua; cũ hơn thì đã đứt
     * (hiện 0) mà không cần việc chạy lúc nửa đêm. atRisk = chuỗi đang sống nhưng hôm nay chưa đạt. Dùng chung với màn Tiến bộ.
     */
    public StreakResponse streakOf(User user, LocalDate today, boolean achievedToday) {
        LocalDate last = user.getLastGoalDate();
        boolean alive = last != null && !last.isBefore(today.minusDays(1));
        int current = alive ? user.getStreakCurrent() : 0;
        return new StreakResponse(current, user.getStreakBest(), !achievedToday && current > 0);
    }

    /**
     * Các buổi đã luyện trong một ngày (mới nhất trước, tối đa 50) để hiện ở "Hôm nay bạn đã luyện". Tải thông tin những người cùng luyện bằng MỘT câu
     * truy vấn gộp (findAllById) rồi ghép lại trong bộ nhớ, thay vì hỏi từng người một (tránh "N+1 truy vấn"). Người đã xóa tài khoản thì peer là null.
     */
    private List<PracticeSessionResponse> sessionsOf(Long userId, LocalDate day) {
        List<PracticeLog> rows = logs.findTop50ByUserIdAndActivityDateOrderByStartedAtDesc(userId, day);
        Set<Long> peerIds = rows.stream().map(PracticeLog::getPeerId).filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Map<Long, User> peers = peerIds.isEmpty() ? Map.of()
                : users.findAllById(peerIds).stream().collect(Collectors.toMap(User::getId, Function.identity()));
        return rows.stream().map(r -> {
            User peer = r.getPeerId() == null ? null : peers.get(r.getPeerId());
            PracticePeerResponse peerDto = peer == null ? null
                    : new PracticePeerResponse(peer.getId(), peer.getDisplayName(), peer.getAvatarUrl());
            return new PracticeSessionResponse(r.getId(), r.getKind(), r.getTopic(), peerDto, r.getDurationSeconds(), r.getStartedAt());
        }).toList();
    }

    /**
     * KHÓA MỤC TIÊU CỦA HÔM NAY ngay trước khi người dùng đổi mục tiêu: tạo dòng của hôm nay với mục tiêu CŨ (nếu chưa có dòng).
     * Nhờ vậy mục tiêu mới chỉ áp dụng từ ngày mai ("Mục tiêu mới được áp dụng vào ngày mai"), đổi giữa ngày không làm hôm nay
     * từ "đang đạt" thành "chưa đạt" và không làm chuỗi sai. Gọi trong cùng giao dịch với việc sửa hồ sơ.
     */
    @Transactional
    public void lockTodayGoal(Long userId, int currentGoalMinutes) {
        days.openDayWithGoal(userId, calendar.today(), currentGoalMinutes);
    }
}

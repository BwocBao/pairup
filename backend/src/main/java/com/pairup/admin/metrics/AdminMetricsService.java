package com.pairup.admin.metrics;

import com.pairup.admin.metrics.dto.AdminDailyMetricsResponse;
import com.pairup.admin.metrics.dto.AdminMatchingMetricsResponse;
import com.pairup.admin.metrics.dto.AdminOverviewResponse;
import com.pairup.admin.metrics.dto.AdminSafetyMetricsResponse;
import com.pairup.common.error.ApiException;
import com.pairup.progress.service.GoalCalendar;
import com.pairup.realtime.service.WebSocketSessionRegistry;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Số liệu cho trang tổng quan của admin: tức thời (overview), theo ngày (daily), chất lượng ghép cặp (matching) và an toàn (safety).
 *
 * GIỚI HẠN cần nói thẳng:
 *  - "Đang online" đếm từ sổ WebSocket trong RAM của máy chủ này (đúng khi chạy một máy chủ, như triển khai hiện tại).
 *  - Thời gian chờ ghép và tỉ lệ hủy tìm CHƯA đo được vì hệ thống không lưu sự kiện vào/ra hàng đợi (chỉ lưu người đang chờ); thêm khi có bảng sự kiện.
 *  - Số liệu AI (buổi với AI, độ trễ, lỗi) chờ Module 8; các cột sessionsAi, minutesAi hiện luôn bằng 0.
 */
@Service
public class AdminMetricsService {

    public static final int DEFAULT_DAYS = 7;
    public static final int DEFAULT_SAFETY_DAYS = 30;
    public static final int MAX_DAYS = 90;
    /** Một buổi ghép cặp "thành công" khi hai người nói chuyện được từ ngần này giây. */
    static final int MEANINGFUL_SECONDS = 60;
    private static final java.util.List<String> REASONS = java.util.List.of("INSULT", "HARASSMENT", "SPAM", "OTHER");
    private static final java.util.List<String> REPORT_STATUSES = java.util.List.of("PENDING", "RESOLVED", "IGNORED");

    private final AdminMetricsRepository repository;
    private final WebSocketSessionRegistry sockets;
    private final GoalCalendar calendar;

    public AdminMetricsService(AdminMetricsRepository repository, WebSocketSessionRegistry sockets, GoalCalendar calendar) {
        this.repository = repository;
        this.sockets = sockets;
        this.calendar = calendar;
    }

    @Transactional(readOnly = true)
    public AdminOverviewResponse overview() {
        var o = repository.overview();
        return new AdminOverviewResponse(sockets.onlineUsers(), o.activeSessions(), o.waitingUsers(), o.pendingReports(), o.totalUsers(), o.bannedUsers());
    }

    /** {@code days} ngày gần nhất tính cả hôm nay (mặc định 7), mỗi ngày một phần tử. */
    @Transactional(readOnly = true)
    public AdminDailyMetricsResponse daily(Integer days) {
        int n = checkDays(days, DEFAULT_DAYS);
        LocalDate today = calendar.today();
        return new AdminDailyMetricsResponse(repository.daily(today.minusDays(n - 1L), today, calendar.zone().getId()));
    }

    @Transactional(readOnly = true)
    public AdminMatchingMetricsResponse matching(Integer days) {
        int n = checkDays(days, DEFAULT_DAYS);
        var c = repository.matching(Instant.now().minus(Duration.ofDays(n)), MEANINGFUL_SECONDS);
        long rated = c.ratingsUp() + c.ratingsDown();
        return new AdminMatchingMetricsResponse(n, c.sessions(), c.ended(), rate(c.meaningful(), c.ended()), rate(c.next(), c.ended()),
                rate(c.disconnect(), c.ended()), c.avgDuration() == null ? null : Math.round(c.avgDuration() * 10) / 10.0, rate(c.ratingsUp(), rated));
    }

    @Transactional(readOnly = true)
    public AdminSafetyMetricsResponse safety(Integer days) {
        int n = checkDays(days, DEFAULT_SAFETY_DAYS);
        LocalDate today = calendar.today();
        Instant since = today.minusDays(n - 1L).atStartOfDay(calendar.zone()).toInstant();
        return new AdminSafetyMetricsResponse(n, filled(REASONS, repository.reportsGroupedBy("reason", since)),
                filled(REPORT_STATUSES, repository.reportsGroupedBy("status", since)),
                repository.bansByDay(today.minusDays(n - 1L), today, calendar.zone().getId()));
    }

    /** Tỉ lệ từ 0 đến 1 làm tròn 3 chữ số; null nếu không có mẫu. */
    private static Double rate(long part, long total) {
        return total == 0 ? null : Math.round(part * 1000.0 / total) / 1000.0;
    }

    /** Đủ mọi khóa theo thứ tự cố định, khóa không có dòng thì 0. */
    private static Map<String, Long> filled(java.util.List<String> keys, Map<String, Long> found) {
        Map<String, Long> out = new LinkedHashMap<>();
        keys.forEach(k -> out.put(k, found.getOrDefault(k, 0L)));
        return out;
    }

    private static int checkDays(Integer days, int fallback) {
        int n = days == null ? fallback : days;
        if (n < 1 || n > MAX_DAYS) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "days từ 1 đến " + MAX_DAYS);
        }
        return n;
    }
}

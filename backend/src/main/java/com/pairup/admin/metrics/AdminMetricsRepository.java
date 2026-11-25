package com.pairup.admin.metrics;

import com.pairup.admin.metrics.dto.AdminDailyMetricsResponse;
import com.pairup.admin.metrics.dto.AdminMatchingMetricsResponse;
import com.pairup.admin.metrics.dto.AdminSafetyMetricsResponse;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Truy vấn số liệu cho trang tổng quan của admin (chỉ đọc). Mọi con số tính trực tiếp từ các bảng có sẵn, không có bảng thống kê riêng, nên luôn khớp dữ liệu thật.
 * Ngày luôn tính theo múi giờ truyền vào (giờ Việt Nam), cùng quy ước với ngày luyện của người dùng.
 */
@Repository
public class AdminMetricsRepository {

    /** Kết quả đếm tức thời. */
    public record Overview(long activeSessions, long waitingUsers, long pendingReports, long totalUsers, long bannedUsers) {
    }

    /** Thô của chất lượng ghép cặp (đếm), chưa chia thành tỉ lệ. */
    public record MatchingCounts(long sessions, long ended, long meaningful, long next, long disconnect, Double avgDuration, long ratingsUp, long ratingsDown) {
    }

    /** Thô của hàng đợi ghép cặp (từ match_queue_log): số lượt theo kết cục, thời gian chờ của các lượt được ghép. Chưa chia thành tỉ lệ. */
    public record QueueCounts(long matched, long cancelled, long disconnected, Double avgWait, Double p95Wait) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    public AdminMetricsRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Năm con số tức thời của tab Tổng quan, đếm trong MỘT câu SQL: phiên đang diễn ra (ghép cặp ACTIVE + cuộc gọi bạn bè ACCEPTED), người đang chờ ghép, báo cáo chờ xử lý, tổng và số người bị khóa. */
    public Overview overview() {
        return jdbc.queryForObject("""
                SELECT (SELECT COUNT(*) FROM match_session WHERE status = 'ACTIVE') + (SELECT COUNT(*) FROM direct_call WHERE status = 'ACCEPTED') AS active_sessions,
                       (SELECT COUNT(*) FROM match_queue) AS waiting,
                       (SELECT COUNT(*) FROM report WHERE status = 'PENDING') AS pending_reports,
                       (SELECT COUNT(*) FROM users) AS total_users,
                       (SELECT COUNT(*) FROM users WHERE status = 'BANNED') AS banned_users
                """, new MapSqlParameterSource(), (rs, i) -> new Overview(rs.getLong("active_sessions"), rs.getLong("waiting"), rs.getLong("pending_reports"),
                rs.getLong("total_users"), rs.getLong("banned_users")));
    }

    /** Mỗi ngày từ {@code from} đến {@code to} (kể cả hai đầu) một dòng, ngày trống toàn 0. Ngày của tài khoản mới tính theo {@code zone}. */
    public List<AdminDailyMetricsResponse.Day> daily(LocalDate from, LocalDate to, String zone) {
        return jdbc.query("""
                SELECT d.day,
                       (SELECT COUNT(*) FROM users u WHERE CAST(u.created_at AT TIME ZONE CAST(:zone AS text) AS date) = d.day) AS new_users,
                       COALESCE(a.active_users, 0) AS active_users, COALESCE(a.sessions_human, 0) AS sessions_human, COALESCE(a.sessions_ai, 0) AS sessions_ai,
                       COALESCE(a.minutes_human, 0) AS minutes_human, COALESCE(a.minutes_ai, 0) AS minutes_ai
                FROM (SELECT CAST(g AS date) AS day FROM generate_series(CAST(:from AS date), CAST(:to AS date), INTERVAL '1 day') g) d
                LEFT JOIN (
                    SELECT activity_date,
                           COUNT(*) FILTER (WHERE seconds_ai + seconds_human > 0 OR sessions_ai + sessions_human > 0) AS active_users,
                           SUM(sessions_human) AS sessions_human, SUM(sessions_ai) AS sessions_ai,
                           ROUND(SUM(seconds_human) / 60.0, 1) AS minutes_human, ROUND(SUM(seconds_ai) / 60.0, 1) AS minutes_ai
                    FROM daily_activity WHERE activity_date BETWEEN CAST(:from AS date) AND CAST(:to AS date) GROUP BY activity_date
                ) a ON a.activity_date = d.day
                ORDER BY d.day
                """, new MapSqlParameterSource("from", Date.valueOf(from)).addValue("to", Date.valueOf(to)).addValue("zone", zone),
                (rs, i) -> new AdminDailyMetricsResponse.Day(rs.getDate("day").toLocalDate(), rs.getLong("new_users"), rs.getLong("active_users"),
                        rs.getLong("sessions_human"), rs.getLong("sessions_ai"), rs.getDouble("minutes_human"), rs.getDouble("minutes_ai")));
    }

    /** Các buổi ghép cặp bắt đầu từ {@code since}; một buổi "có ý nghĩa" khi nói chuyện được từ {@code meaningfulSeconds} giây. */
    public MatchingCounts matching(Instant since, int meaningfulSeconds) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) AS sessions,
                       COUNT(*) FILTER (WHERE m.status = 'ENDED') AS ended,
                       COUNT(*) FILTER (WHERE m.status = 'ENDED' AND cs.duration_seconds >= :meaningful) AS meaningful,
                       COUNT(*) FILTER (WHERE m.end_reason = 'NEXT') AS next_count,
                       COUNT(*) FILTER (WHERE m.end_reason = 'DISCONNECT') AS disconnect_count,
                       AVG(cs.duration_seconds) FILTER (WHERE m.status = 'ENDED') AS avg_duration,
                       COUNT(*) FILTER (WHERE m.rating_a = 1) + COUNT(*) FILTER (WHERE m.rating_b = 1) AS ratings_up,
                       COUNT(*) FILTER (WHERE m.rating_a = -1) + COUNT(*) FILTER (WHERE m.rating_b = -1) AS ratings_down
                FROM match_session m LEFT JOIN call_session cs ON cs.match_session_id = m.id
                WHERE m.started_at >= :since
                """, new MapSqlParameterSource("since", java.sql.Timestamp.from(since)).addValue("meaningful", meaningfulSeconds),
                (rs, i) -> new MatchingCounts(rs.getLong("sessions"), rs.getLong("ended"), rs.getLong("meaningful"), rs.getLong("next_count"),
                        rs.getLong("disconnect_count"), (Double) (rs.getObject("avg_duration") == null ? null : rs.getDouble("avg_duration")),
                        rs.getLong("ratings_up"), rs.getLong("ratings_down")));
    }

    /**
     * Các lượt rời hàng đợi từ {@code since} (theo lúc rời). Thời gian chờ chỉ tính cho lượt được ghép (MATCHED): lượt hủy hay rớt mạng
     * chờ bao lâu là chuyện khác (người ta bỏ cuộc), trộn vào sẽ làm thời gian chờ ghép trông tốt hơn thực tế. Lượt bị khóa (BANNED) không tính vào đâu cả.
     * Thời gian chờ âm (hai đồng hồ lệch nhau khi chạy nhiều máy) được đưa về 0.
     */
    public QueueCounts queue(Instant since) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FILTER (WHERE outcome = 'MATCHED') AS matched,
                       COUNT(*) FILTER (WHERE outcome = 'CANCELLED') AS cancelled,
                       COUNT(*) FILTER (WHERE outcome = 'DISCONNECTED') AS disconnected,
                       AVG(GREATEST(EXTRACT(EPOCH FROM left_at - enqueued_at), 0)) FILTER (WHERE outcome = 'MATCHED') AS avg_wait,
                       PERCENTILE_CONT(0.95) WITHIN GROUP (ORDER BY GREATEST(EXTRACT(EPOCH FROM left_at - enqueued_at), 0))
                           FILTER (WHERE outcome = 'MATCHED') AS p95_wait
                FROM match_queue_log
                WHERE left_at >= :since
                """, new MapSqlParameterSource("since", java.sql.Timestamp.from(since)),
                (rs, i) -> new QueueCounts(rs.getLong("matched"), rs.getLong("cancelled"), rs.getLong("disconnected"),
                        (Double) (rs.getObject("avg_wait") == null ? null : rs.getDouble("avg_wait")),
                        (Double) (rs.getObject("p95_wait") == null ? null : rs.getDouble("p95_wait"))));
    }

    /**
     * Các lượt tìm bạn rời hàng đợi từ {@code since}, chia theo GIỜ TRONG NGÀY ({@code zone}), gộp mọi ngày của khoảng. Luôn đủ 24 dòng (giờ trống toàn 0).
     * Cùng quy ước với {@link #queue}: thời gian chờ chỉ tính lượt ĐƯỢC GHÉP, thời gian chờ âm đưa về 0, lượt bị khóa (BANNED) không tính.
     */
    public List<AdminMatchingMetricsResponse.HourBucket> queueByHour(Instant since, String zone) {
        return jdbc.query("""
                SELECT h.hour,
                       COALESCE(q.matched, 0) + COALESCE(q.cancelled, 0) + COALESCE(q.disconnected, 0) AS searches,
                       COALESCE(q.matched, 0) AS matched, q.avg_wait
                FROM generate_series(0, 23) AS h(hour)
                LEFT JOIN (
                    SELECT CAST(EXTRACT(HOUR FROM left_at AT TIME ZONE CAST(:zone AS text)) AS int) AS hour,
                           COUNT(*) FILTER (WHERE outcome = 'MATCHED') AS matched,
                           COUNT(*) FILTER (WHERE outcome = 'CANCELLED') AS cancelled,
                           COUNT(*) FILTER (WHERE outcome = 'DISCONNECTED') AS disconnected,
                           AVG(GREATEST(EXTRACT(EPOCH FROM left_at - enqueued_at), 0)) FILTER (WHERE outcome = 'MATCHED') AS avg_wait
                    FROM match_queue_log WHERE left_at >= :since GROUP BY 1
                ) q ON q.hour = h.hour
                ORDER BY h.hour
                """, new MapSqlParameterSource("since", java.sql.Timestamp.from(since)).addValue("zone", zone), (rs, i) -> {
            long searches = rs.getLong("searches");
            long matched = rs.getLong("matched");
            Double avgWait = rs.getObject("avg_wait") == null ? null : rs.getDouble("avg_wait");
            return new AdminMatchingMetricsResponse.HourBucket(rs.getInt("hour"), searches, matched,
                    searches == 0 ? null : Math.round(matched * 1000.0 / searches) / 1000.0, avgWait == null ? null : Math.round(avgWait * 10) / 10.0);
        });
    }

    /** Số báo cáo gửi mỗi ngày (theo {@code zone}), đủ mọi ngày từ {@code from} đến {@code to}. */
    public List<AdminSafetyMetricsResponse.DayCount> reportsByDay(LocalDate from, LocalDate to, String zone) {
        return jdbc.query("""
                SELECT d.day, COALESCE(r.n, 0) AS n
                FROM (SELECT CAST(g AS date) AS day FROM generate_series(CAST(:from AS date), CAST(:to AS date), INTERVAL '1 day') g) d
                LEFT JOIN (
                    SELECT CAST(created_at AT TIME ZONE CAST(:zone AS text) AS date) AS day, COUNT(*) AS n FROM report GROUP BY 1
                ) r ON r.day = d.day
                ORDER BY d.day
                """, new MapSqlParameterSource("from", Date.valueOf(from)).addValue("to", Date.valueOf(to)).addValue("zone", zone),
                (rs, i) -> new AdminSafetyMetricsResponse.DayCount(rs.getDate("day").toLocalDate(), rs.getLong("n")));
    }

    /**
     * Kết quả chấm điểm độc hại của các báo cáo gửi từ {@code since}: số báo cáo theo ai_status, số báo cáo kết luận TOXIC, và tổng số tin đã chấm / tin độc hại
     * (cộng cột ai_messages_scored và ai_messages_toxic của các báo cáo đã chấm xong; báo cáo chấm trước V28 không có hai cột này nên không được cộng).
     */
    public AdminSafetyMetricsResponse.AiTriage triage(Instant since) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FILTER (WHERE ai_status = 'DONE') AS done,
                       COUNT(*) FILTER (WHERE ai_status = 'PENDING') AS pending,
                       COUNT(*) FILTER (WHERE ai_status = 'FAILED') AS failed,
                       COUNT(*) FILTER (WHERE ai_status = 'NONE') AS none,
                       COUNT(*) FILTER (WHERE ai_status = 'DONE' AND ai_label = 'TOXIC') AS toxic_reports,
                       COALESCE(SUM(ai_messages_scored) FILTER (WHERE ai_status = 'DONE'), 0) AS scored,
                       COALESCE(SUM(ai_messages_toxic) FILTER (WHERE ai_status = 'DONE'), 0) AS toxic
                FROM report WHERE created_at >= :since
                """, new MapSqlParameterSource("since", java.sql.Timestamp.from(since)), (rs, i) -> {
            long done = rs.getLong("done");
            long toxicReports = rs.getLong("toxic_reports");
            long scored = rs.getLong("scored");
            long toxic = rs.getLong("toxic");
            return new AdminSafetyMetricsResponse.AiTriage(done, rs.getLong("pending"), rs.getLong("failed"), rs.getLong("none"),
                    toxicReports, done == 0 ? null : Math.round(toxicReports * 1000.0 / done) / 1000.0,
                    scored, toxic, scored == 0 ? null : Math.round(toxic * 1000.0 / scored) / 1000.0);
        });
    }

    /** Số báo cáo gửi từ {@code since}, nhóm theo một cột ({@code reason} hoặc {@code status}); chỉ trả những giá trị có dòng. */
    public Map<String, Long> reportsGroupedBy(String column, Instant since) {
        if (!column.equals("reason") && !column.equals("status")) {
            throw new IllegalArgumentException(column);
        }
        Map<String, Long> out = new LinkedHashMap<>();
        jdbc.query("SELECT " + column + " AS k, COUNT(*) AS n FROM report WHERE created_at >= :since GROUP BY " + column,
                new MapSqlParameterSource("since", java.sql.Timestamp.from(since)), rs -> {
                    out.put(rs.getString("k"), rs.getLong("n"));
                });
        return out;
    }

    /** Số lần khóa tài khoản mỗi ngày (theo nhật ký admin), đủ mọi ngày từ {@code from} đến {@code to}. */
    public List<AdminSafetyMetricsResponse.DayCount> bansByDay(LocalDate from, LocalDate to, String zone) {
        return jdbc.query("""
                SELECT d.day, COALESCE(b.n, 0) AS n
                FROM (SELECT CAST(g AS date) AS day FROM generate_series(CAST(:from AS date), CAST(:to AS date), INTERVAL '1 day') g) d
                LEFT JOIN (
                    SELECT CAST(created_at AT TIME ZONE CAST(:zone AS text) AS date) AS day, COUNT(*) AS n
                    FROM admin_action_log WHERE action = 'BAN_USER' GROUP BY 1
                ) b ON b.day = d.day
                ORDER BY d.day
                """, new MapSqlParameterSource("from", Date.valueOf(from)).addValue("to", Date.valueOf(to)).addValue("zone", zone),
                (rs, i) -> new AdminSafetyMetricsResponse.DayCount(rs.getDate("day").toLocalDate(), rs.getLong("n")));
    }
}

package com.pairup.admin.user;

import com.pairup.admin.user.dto.AdminDeviceResponse;
import com.pairup.admin.user.dto.AdminUserStatsResponse;
import com.pairup.admin.user.dto.AdminUserSummaryResponse;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Các truy vấn ĐỌC của trang quản trị về người dùng: danh sách có tìm kiếm và lọc, số liệu tổng hợp, thiết bị. Dùng JdbcTemplate vì đây là truy vấn chỉ đọc
 * nối nhiều bảng và kết quả là các cột rời, không phải entity. Việc GHI (khóa, mở khóa) nằm ở AdminUserService.
 */
@Repository
public class AdminUserRepository {

    private static final String SUMMARY_COLUMNS = "id, email, display_name, avatar_url, level, role, status, email_verified, created_at, last_login_at";

    private final NamedParameterJdbcTemplate jdbc;

    public AdminUserRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Tìm người dùng, mã lớn trước (mới tạo nhất trước), phân trang theo mã. {@code query} khớp một phần email hoặc tên (không phân biệt hoa thường),
     * hoặc đúng mã người dùng nếu là số. Mọi bộ lọc (query, status, role, beforeId) có thể null = không lọc.
     */
    public List<AdminUserSummaryResponse> search(String query, String status, String role, Long beforeId, int limit) {
        String trimmed = query == null ? null : query.trim();
        String q = trimmed == null || trimmed.isEmpty() ? null : trimmed;
        return jdbc.query("SELECT " + SUMMARY_COLUMNS + " FROM users "
                        + "WHERE id < COALESCE(CAST(:before AS bigint), 9223372036854775807) "
                        + "AND (CAST(:status AS text) IS NULL OR status = :status) "
                        + "AND (CAST(:role AS text) IS NULL OR role = :role) "
                        + "AND (CAST(:q AS text) IS NULL OR email ILIKE :pattern ESCAPE '\\' OR display_name ILIKE :pattern ESCAPE '\\' "
                        + "     OR CAST(id AS text) = :q) "
                        + "ORDER BY id DESC LIMIT :limit",
                new MapSqlParameterSource("before", beforeId).addValue("status", status).addValue("role", role)
                        .addValue("q", q).addValue("pattern", q == null ? null : "%" + escapeLike(q) + "%").addValue("limit", limit),
                (rs, i) -> summary(rs));
    }

    /** Một người dùng theo mã, rỗng nếu không có. */
    public java.util.Optional<AdminUserSummaryResponse> findSummary(long userId) {
        return jdbc.query("SELECT " + SUMMARY_COLUMNS + " FROM users WHERE id = :id", new MapSqlParameterSource("id", userId), (rs, i) -> summary(rs))
                .stream().findFirst();
    }

    /** Số liệu tổng hợp của một người, bằng MỘT truy vấn gồm các truy vấn con đếm. */
    public AdminUserStatsResponse stats(long userId) {
        return jdbc.queryForObject("""
                SELECT
                  (SELECT COALESCE(SUM(seconds_ai + seconds_human), 0) FROM daily_activity WHERE user_id = :id) AS total_seconds,
                  (SELECT COUNT(*) FROM match_session WHERE status = 'ENDED' AND (user_a_id = :id OR user_b_id = :id)) AS match_sessions,
                  (SELECT COUNT(*) FROM conversation WHERE friend_status = 'FRIENDS' AND (user_a_id = :id OR user_b_id = :id)) AS friends,
                  (SELECT COUNT(*) FROM report WHERE reported_id = :id) AS reports_received,
                  (SELECT COUNT(DISTINCT reporter_id) FROM report WHERE reported_id = :id) AS distinct_reporters,
                  (SELECT COUNT(*) FROM report WHERE reporter_id = :id) AS reports_sent
                """, new MapSqlParameterSource("id", userId),
                (rs, i) -> new AdminUserStatsResponse(rs.getLong("total_seconds"), rs.getLong("match_sessions"), rs.getLong("friends"),
                        rs.getLong("reports_received"), rs.getLong("distinct_reporters"), rs.getLong("reports_sent")));
    }

    /**
     * Các thiết bị của một người: mỗi họ refresh token một dòng (token MỚI NHẤT của họ), hoạt động gần nhất trước, tối đa 20. Thiết bị "còn dùng"
     * khi token mới nhất chưa dùng, chưa thu hồi và chưa hết hạn.
     */
    public List<AdminDeviceResponse> devices(long userId) {
        return jdbc.query("""
                SELECT * FROM (
                  SELECT DISTINCT ON (family_id) family_id, device_name, device_info, ip, created_at,
                         (used_at IS NULL AND revoked_at IS NULL AND expires_at > now()) AS active
                  FROM refresh_token WHERE user_id = :id ORDER BY family_id, id DESC
                ) latest ORDER BY created_at DESC LIMIT 20
                """, new MapSqlParameterSource("id", userId),
                (rs, i) -> new AdminDeviceResponse(rs.getObject("family_id", UUID.class), rs.getString("device_name"), rs.getString("device_info"),
                        rs.getString("ip"), rs.getTimestamp("created_at").toInstant(), rs.getBoolean("active")));
    }

    private static AdminUserSummaryResponse summary(ResultSet rs) throws SQLException {
        java.sql.Timestamp lastLogin = rs.getTimestamp("last_login_at");
        Instant last = lastLogin == null ? null : lastLogin.toInstant();
        return new AdminUserSummaryResponse(rs.getLong("id"), rs.getString("email"), rs.getString("display_name"), rs.getString("avatar_url"),
                rs.getString("level"), rs.getString("role"), rs.getString("status"), rs.getBoolean("email_verified"),
                rs.getTimestamp("created_at").toInstant(), last);
    }

    /** Thoát các ký tự đặc biệt của LIKE (% _ \) để người tìm gõ "50%" hay "a_b" thì khớp đúng chữ đó, không thành ký tự đại diện. */
    static String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}

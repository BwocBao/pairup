package com.pairup.admin.report;

import com.pairup.admin.report.dto.AdminReportDetailResponse;
import com.pairup.admin.report.dto.AdminReportPartyResponse;
import com.pairup.admin.report.dto.AdminReportSummaryResponse;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Truy vấn của trang quản trị về báo cáo: danh sách ưu tiên, chi tiết, đoạn chat, và ghi kết quả xử lý. Dùng JdbcTemplate vì đọc nối nhiều bảng ra các cột rời.
 * Admin chỉ đọc được chat của cuộc trò chuyện ĐÃ BỊ BÁO CÁO (đường duy nhất vào tin nhắn ở đây là qua một báo cáo).
 */
@Repository
public class AdminReportRepository {

    /** Một buổi ghép cặp kèm khóa cặp (để tìm cuộc trò chuyện giữa hai người). */
    public record SessionRow(AdminReportDetailResponse.Session session, String pairKey) {
    }

    /**
     * Cột của một báo cáo kèm người báo cáo, người bị báo cáo, người xử lý, và số người KHÁC NHAU đã báo cáo người bị báo cáo (c.n, tính bằng JOIN LATERAL để dùng
     * lại được cả trong SELECT lẫn ORDER BY).
     */
    private static final String SELECT = """
            SELECT r.id, r.status, r.reason, r.description, r.created_at, r.call_session_id, r.conversation_id,
                   r.reporter_id, rp.email AS reporter_email, rp.display_name AS reporter_name, rp.status AS reporter_status,
                   r.reported_id, rd.email AS reported_email, rd.display_name AS reported_name, rd.status AS reported_status,
                   c.n AS distinct_reporters, r.ai_status, r.ai_label, r.ai_score, r.ai_reason,
                   r.handled_by, h.display_name AS handled_by_name, r.handled_at
            FROM report r
            JOIN users rp ON rp.id = r.reporter_id
            JOIN users rd ON rd.id = r.reported_id
            LEFT JOIN users h ON h.id = r.handled_by
            JOIN LATERAL (SELECT COUNT(DISTINCT x.reporter_id) AS n FROM report x WHERE x.reported_id = r.reported_id) c ON TRUE
            """;

    private static final String WHERE_FILTER = """
            WHERE (CAST(:status AS text) IS NULL OR r.status = :status)
              AND (CAST(:reason AS text) IS NULL OR r.reason = :reason)
            """;

    /**
     * Chờ xử lý trước; trong nhóm chờ: nhiều người báo cáo nhất trước, rồi điểm AI cao trước (chưa có điểm xếp sau), rồi cũ trước.
     * Nhóm đã xử lý: mới xử lý trước. Mã báo cáo làm khóa phụ cuối để thứ tự (và phân trang) luôn ổn định.
     */
    private static final String ORDER = """
            ORDER BY (r.status = 'PENDING') DESC,
                     CASE WHEN r.status = 'PENDING' THEN c.n END DESC NULLS LAST,
                     CASE WHEN r.status = 'PENDING' THEN r.ai_score END DESC NULLS LAST,
                     CASE WHEN r.status = 'PENDING' THEN r.created_at END ASC NULLS LAST,
                     r.handled_at DESC NULLS LAST,
                     r.id DESC
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public AdminReportRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<AdminReportSummaryResponse> list(String status, String reason, int limit, int offset) {
        return jdbc.query(SELECT + WHERE_FILTER + ORDER + " LIMIT :limit OFFSET :offset",
                new MapSqlParameterSource("status", status).addValue("reason", reason).addValue("limit", limit).addValue("offset", offset),
                (rs, i) -> summary(rs));
    }

    public long count(String status, String reason) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM report r " + WHERE_FILTER,
                new MapSqlParameterSource("status", status).addValue("reason", reason), Long.class);
    }

    public Optional<AdminReportSummaryResponse> find(long id) {
        return jdbc.query(SELECT + " WHERE r.id = :id", new MapSqlParameterSource("id", id), (rs, i) -> summary(rs)).stream().findFirst();
    }

    /**
     * Chuyển báo cáo sang đang chờ chấm điểm AI (ai_status = PENDING) và xóa lý do cũ, trong MỘT câu UPDATE có điều kiện: chỉ báo cáo đang FAILED hoặc NONE và nhắm
     * vào một cuộc trò chuyện (có tin chữ để chấm). Trả true nếu câu này là người thắng; false nếu báo cáo không còn ở trạng thái đó (hai admin cùng bấm, hoặc worker vừa chấm xong).
     */
    public boolean markTriagePending(long id) {
        return jdbc.update("UPDATE report SET ai_status = 'PENDING', ai_label = NULL, ai_score = NULL, ai_reason = NULL, ai_messages_scored = NULL, ai_messages_toxic = NULL "
                        + "WHERE id = :id AND ai_status IN ('FAILED', 'NONE') AND conversation_id IS NOT NULL",
                new MapSqlParameterSource("id", id)) == 1;
    }

    /** Mã các báo cáo chấm LỖI (FAILED) có thể chấm lại (nhắm vào cuộc trò chuyện), cũ trước, tối đa {@code limit}. */
    public List<Long> failedTriageIds(int limit) {
        return jdbc.queryForList("SELECT id FROM report WHERE ai_status = 'FAILED' AND conversation_id IS NOT NULL ORDER BY id LIMIT :limit",
                new MapSqlParameterSource("limit", limit), Long.class);
    }

    /** Buổi ghép cặp của một phòng gọi; rỗng nếu phòng gọi này không thuộc buổi ghép cặp nào. */
    public Optional<SessionRow> sessionOf(UUID callSessionId) {
        return jdbc.query("""
                SELECT m.id, m.topic, m.status, m.end_reason, m.started_at, m.ended_at, cs.duration_seconds, m.pair_key
                FROM call_session cs JOIN match_session m ON m.id = cs.match_session_id
                WHERE cs.id = :id
                """, new MapSqlParameterSource("id", callSessionId),
                (rs, i) -> new SessionRow(new AdminReportDetailResponse.Session(rs.getObject("id", UUID.class), rs.getString("topic"), rs.getString("status"),
                        rs.getString("end_reason"), instant(rs, "started_at"), instant(rs, "ended_at"), (Integer) rs.getObject("duration_seconds")),
                        rs.getString("pair_key"))).stream().findFirst();
    }

    /** Mã cuộc trò chuyện của một cặp (khóa "nhỏ:lớn"); rỗng nếu hai người chưa nhắn tin với nhau. */
    public Optional<Long> conversationOf(String pairKey) {
        return jdbc.query("SELECT id FROM conversation WHERE pair_key = :key", new MapSqlParameterSource("key", pairKey), (rs, i) -> rs.getLong(1))
                .stream().findFirst();
    }

    /**
     * Tối đa {@code limit} tin gần nhất của cuộc trò chuyện, chỉ lấy đến {@code until} (lúc gửi báo cáo), trả CŨ ĐẾN MỚI. {@code role} xác định
     * người gửi là người báo cáo hay người bị báo cáo.
     */
    public List<AdminReportDetailResponse.Message> messages(long conversationId, Instant until, int limit, long reporterId, long reportedId) {
        List<AdminReportDetailResponse.Message> rows = new ArrayList<>(jdbc.query("""
                SELECT id, sender_id, content, created_at, type, image_url, edited_at, original_content, deleted_at FROM direct_message
                WHERE conversation_id = :conversation AND created_at <= :until
                ORDER BY id DESC LIMIT :limit
                """, new MapSqlParameterSource("conversation", conversationId).addValue("until", java.sql.Timestamp.from(until)).addValue("limit", limit),
                (rs, i) -> {
                    long sender = rs.getLong("sender_id");
                    // admin đọc nội dung THẬT dù người gửi đã sửa (kèm bản gốc) hay thu hồi (còn nếu người kia đã báo cáo, xem MessageService.delete)
                    return new AdminReportDetailResponse.Message(rs.getLong("id"), sender, sender == reportedId ? "REPORTED" : sender == reporterId ? "REPORTER" : "OTHER",
                            rs.getString("content"), instant(rs, "created_at"), rs.getString("type"), rs.getString("image_url"),
                            rs.getTimestamp("edited_at") == null ? null : instant(rs, "edited_at"), rs.getString("original_content"),
                            rs.getTimestamp("deleted_at") != null);
                }));
        Collections.reverse(rows);
        return rows;
    }

    /** Các báo cáo khác cùng nhắm vào một người (trừ báo cáo đang xem), mới nhất trước. */
    public List<AdminReportDetailResponse.Related> related(long reportedId, long excludeId, int limit) {
        return jdbc.query("""
                SELECT r.id, r.reporter_id, u.display_name, r.reason, r.status, r.created_at
                FROM report r JOIN users u ON u.id = r.reporter_id
                WHERE r.reported_id = :reported AND r.id <> :exclude
                ORDER BY r.id DESC LIMIT :limit
                """, new MapSqlParameterSource("reported", reportedId).addValue("exclude", excludeId).addValue("limit", limit),
                (rs, i) -> new AdminReportDetailResponse.Related(rs.getLong("id"), rs.getLong("reporter_id"), rs.getString("display_name"), rs.getString("reason"),
                        rs.getString("status"), instant(rs, "created_at")));
    }

    /**
     * Chuyển báo cáo từ CHỜ sang {@code newStatus} và ghi người xử lý, trong MỘT câu UPDATE có điều kiện: hai admin cùng bấm thì chỉ một người thắng.
     * Trả true nếu câu này là người thắng; false nếu báo cáo không còn chờ (đã xử lý hoặc không tồn tại).
     */
    public boolean markHandled(long id, String newStatus, long adminId) {
        return jdbc.update("UPDATE report SET status = :status, handled_by = :admin, handled_at = now() WHERE id = :id AND status = 'PENDING'",
                new MapSqlParameterSource("status", newStatus).addValue("admin", adminId).addValue("id", id)) == 1;
    }

    /**
     * Đổi một dòng kết quả thành dòng tóm tắt báo cáo. Một báo cáo thuộc về MỘT trong hai nơi: buổi ghép cặp (có call_session_id, loại SESSION) hoặc cuộc
     * trò chuyện (loại CONVERSATION); targetId lấy theo loại đó. Các cột ai_* có thể trống (chưa chấm hoặc chưa có bộ phân loại), nên điểm AI có thể null.
     */
    private static AdminReportSummaryResponse summary(ResultSet rs) throws SQLException {
        boolean session = rs.getObject("call_session_id") != null;
        java.math.BigDecimal score = rs.getBigDecimal("ai_score");
        return new AdminReportSummaryResponse(rs.getLong("id"), rs.getString("status"), rs.getString("reason"), rs.getString("description"),
                instant(rs, "created_at"), session ? "SESSION" : "CONVERSATION",
                session ? rs.getString("call_session_id") : String.valueOf(rs.getLong("conversation_id")),
                new AdminReportPartyResponse(rs.getLong("reporter_id"), rs.getString("reporter_email"), rs.getString("reporter_name"), rs.getString("reporter_status")),
                new AdminReportPartyResponse(rs.getLong("reported_id"), rs.getString("reported_email"), rs.getString("reported_name"), rs.getString("reported_status")),
                rs.getInt("distinct_reporters"), rs.getString("ai_status"), rs.getString("ai_label"), score == null ? null : score.doubleValue(),
                rs.getString("ai_reason"), (Long) rs.getObject("handled_by"), rs.getString("handled_by_name"), instant(rs, "handled_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        java.sql.Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}

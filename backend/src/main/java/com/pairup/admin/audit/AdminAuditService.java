package com.pairup.admin.audit;

import com.pairup.common.log.EventLog;
import com.pairup.common.web.ClientInfo;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Nhật ký thao tác của admin (bảng admin_action_log): ai làm gì, với đối tượng nào, lúc nào, từ IP nào. Chỉ thêm dòng, không sửa hay xóa.
 * Mỗi thao tác của admin PHẢI ghi một dòng ở đây, trong CÙNG giao dịch với chính thao tác (không ghi được nhật ký thì thao tác cũng hủy), để không có
 * hành động nào của admin mà không để lại dấu vết.
 *
 * Dùng JdbcTemplate: lý do admin nhập (nếu có) được lưu vào cột JSONB bằng jsonb_build_object nên không phải tự ghép chuỗi JSON.
 */
@Service
public class AdminAuditService {

    /** Một dòng nhật ký để hiển thị. {@code reason} và {@code ip} có thể null. */
    public record Entry(long id, long adminId, String adminName, String adminEmail, String action, String targetType, String targetId,
                        String reason, String ip, Instant createdAt) {
    }

    /** Các giá trị của {@code action}. */
    public static final String BAN_USER = "BAN_USER";
    public static final String UNBAN_USER = "UNBAN_USER";
    public static final String RESOLVE_REPORT = "RESOLVE_REPORT";
    public static final String IGNORE_REPORT = "IGNORE_REPORT";
    public static final String CREATE_TOPIC = "CREATE_TOPIC";
    public static final String UPDATE_TOPIC = "UPDATE_TOPIC";
    public static final String HIDE_TOPIC = "HIDE_TOPIC";
    public static final String SHOW_TOPIC = "SHOW_TOPIC";
    public static final String MOVE_TOPIC = "MOVE_TOPIC";
    public static final String CREATE_SCENARIO = "CREATE_SCENARIO";
    public static final String UPDATE_SCENARIO = "UPDATE_SCENARIO";
    public static final String HIDE_SCENARIO = "HIDE_SCENARIO";
    public static final String SHOW_SCENARIO = "SHOW_SCENARIO";
    public static final String RETRIAGE_REPORT = "RETRIAGE_REPORT";

    private final NamedParameterJdbcTemplate jdbc;

    public AdminAuditService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Ghi một dòng. IP lấy từ yêu cầu HTTP đang chạy (xem ClientInfo). {@code reason} null thì cột detail để trống. Gọi trong giao dịch của thao tác.
     */
    public void record(long adminId, String action, String targetType, String targetId, String reason) {
        jdbc.update("INSERT INTO admin_action_log (admin_id, action, target_type, target_id, detail, ip) "
                        + "VALUES (:admin, :action, :targetType, :targetId, "
                        + "CASE WHEN CAST(:reason AS text) IS NULL THEN NULL ELSE jsonb_build_object('reason', CAST(:reason AS text)) END, :ip)",
                new MapSqlParameterSource("admin", adminId).addValue("action", action).addValue("targetType", targetType)
                        .addValue("targetId", targetId).addValue("reason", reason).addValue("ip", ClientInfo.current().ip()));
        // Cùng thao tác cũng ra log luồng (để tìm trong Loki/docker logs); bản đầy đủ, không sửa được, vẫn là bảng admin_action_log.
        // KHÔNG ghi lý do admin gõ vào (văn bản tự do, có thể chứa dữ liệu cá nhân).
        EventLog.info("admin.action", "adminId", adminId, "action", action, "targetType", targetType, "targetId", targetId);
    }

    /** Mọi giá trị hợp lệ của {@code action} (để kiểm tra bộ lọc). */
    public static final java.util.Set<String> ACTIONS = java.util.Set.of(BAN_USER, UNBAN_USER, RESOLVE_REPORT, IGNORE_REPORT,
            CREATE_TOPIC, UPDATE_TOPIC, HIDE_TOPIC, SHOW_TOPIC, MOVE_TOPIC, CREATE_SCENARIO, UPDATE_SCENARIO, HIDE_SCENARIO, SHOW_SCENARIO, RETRIAGE_REPORT);

    /**
     * Nhật ký mới nhất trước. {@code beforeId} rỗng là trang đầu; có giá trị thì chỉ lấy các dòng có mã nhỏ hơn. {@code action} rỗng là mọi hành động.
     * Lấy tối đa {@code limit} dòng.
     */
    public List<Entry> list(Long beforeId, int limit, String action) {
        return jdbc.query("""
                SELECT l.id, l.admin_id, u.display_name, u.email, l.action, l.target_type, l.target_id,
                       l.detail ->> 'reason' AS reason, l.ip, l.created_at
                FROM admin_action_log l JOIN users u ON u.id = l.admin_id
                WHERE l.id < COALESCE(CAST(:before AS bigint), 9223372036854775807)
                  AND (CAST(:action AS text) IS NULL OR l.action = :action)
                ORDER BY l.id DESC LIMIT :limit
                """, new MapSqlParameterSource("before", beforeId).addValue("action", action).addValue("limit", limit),
                (rs, i) -> new Entry(rs.getLong("id"), rs.getLong("admin_id"), rs.getString("display_name"), rs.getString("email"),
                        rs.getString("action"), rs.getString("target_type"), rs.getString("target_id"), rs.getString("reason"),
                        rs.getString("ip"), rs.getTimestamp("created_at").toInstant()));
    }

    /** Dòng nhật ký mới nhất của một hành động trên một đối tượng (ví dụ lý do khóa gần nhất của một người dùng); rỗng nếu chưa có. */
    public java.util.Optional<Entry> latest(String action, String targetType, String targetId) {
        List<Entry> rows = jdbc.query("""
                SELECT l.id, l.admin_id, u.display_name, u.email, l.action, l.target_type, l.target_id,
                       l.detail ->> 'reason' AS reason, l.ip, l.created_at
                FROM admin_action_log l JOIN users u ON u.id = l.admin_id
                WHERE l.action = :action AND l.target_type = :targetType AND l.target_id = :targetId
                ORDER BY l.id DESC LIMIT 1
                """, new MapSqlParameterSource("action", action).addValue("targetType", targetType).addValue("targetId", targetId),
                (rs, i) -> new Entry(rs.getLong("id"), rs.getLong("admin_id"), rs.getString("display_name"), rs.getString("email"),
                        rs.getString("action"), rs.getString("target_type"), rs.getString("target_id"), rs.getString("reason"),
                        rs.getString("ip"), rs.getTimestamp("created_at").toInstant()));
        return rows.stream().findFirst();
    }
}

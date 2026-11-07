package com.pairup.admin.session;

import com.pairup.admin.session.dto.AdminSessionPageResponse;
import com.pairup.common.error.ApiException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.sql.Timestamp;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Các phiên gần đây (chỉ đọc): buổi ghép cặp với người lạ (match_session) và cuộc gọi cho bạn bè (direct_call) gộp thành MỘT danh sách, mới bắt đầu nhất trước.
 * Thời lượng thực tế lấy từ phòng gọi (call_session) của mỗi phiên. Mọi API ở đây yêu cầu role ADMIN (SecurityConfig).
 */
@Tag(name = "9. Quản trị (admin)", description = "API của web admin, chỉ tài khoản có role ADMIN dùng được: đăng nhập, người dùng, báo cáo, phiên, nhật ký, góp ý, số liệu.")
@RestController
@RequestMapping("/api/admin/sessions")
public class AdminSessionController {

    private static final int DEFAULT_LIMIT = 20;
    private static final int MAX_LIMIT = 100;
    private static final Set<String> KINDS = Set.of("MATCH", "DIRECT");
    private static final Set<String> STATUSES = Set.of("ACTIVE", "ENDED", "RINGING", "ACCEPTED", "REJECTED", "EXPIRED", "CANCELLED", "BUSY");

    /** Hai nguồn nối bằng UNION ALL về cùng một dạng cột (a = người thứ nhất, b = người thứ hai). */
    private static final String UNIFIED = """
            (SELECT CAST(m.id AS text) AS id, 'MATCH' AS kind, m.status, m.end_reason, m.topic, m.user_a_id AS a_id, m.user_b_id AS b_id,
                    m.started_at, m.ended_at, cs.duration_seconds
             FROM match_session m LEFT JOIN call_session cs ON cs.match_session_id = m.id
             UNION ALL
             SELECT CAST(d.id AS text), 'DIRECT', d.status, CAST(NULL AS varchar), CAST(NULL AS varchar), d.caller_id, d.callee_id,
                    d.created_at, d.ended_at, cs.duration_seconds
             FROM direct_call d LEFT JOIN call_session cs ON cs.direct_call_id = d.id) s
            """;

    private static final String FILTER = """
            WHERE (CAST(:kind AS text) IS NULL OR s.kind = :kind)
              AND (CAST(:status AS text) IS NULL OR s.status = :status)
              AND (CAST(:user AS bigint) IS NULL OR s.a_id = :user OR s.b_id = :user)
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public AdminSessionController(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Operation(summary = "Các phiên gần đây", description = """
            **Khi nào gọi:** trang Phiên của web admin, hoặc xem các phiên của một người dùng. Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Gộp hai loại:** `MATCH` (buổi ghép cặp với người lạ) và `DIRECT` (cuộc gọi cho bạn bè), mới bắt đầu nhất trước, kèm người tham gia, trạng thái và thời lượng thực tế.

            **Lọc:** `kind` (`MATCH` hoặc `DIRECT`), `status` (`ACTIVE`, `ENDED`, `RINGING`, `ACCEPTED`, `REJECTED`, `EXPIRED`, `CANCELLED`, `BUSY`), `userId` (các phiên có người này tham gia).
            **Phân trang:** `page` bắt đầu từ 0, `limit` từ 1 đến 100 (mặc định 20); `hasMore` và `total` cho biết còn bao nhiêu.
            """)
    @ApiResponse(responseCode = "200", description = "Một trang các phiên (có thể rỗng).")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `kind`, `status`, `page` hoặc `limit` sai giá trị.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @GetMapping
    @Transactional(readOnly = true)
    public AdminSessionPageResponse list(
            @Parameter(description = "Lọc theo loại: MATCH hoặc DIRECT.", example = "MATCH") @RequestParam(required = false) String kind,
            @Parameter(description = "Lọc theo trạng thái.", example = "ENDED") @RequestParam(required = false) String status,
            @Parameter(description = "Chỉ lấy các phiên có người dùng này tham gia.", example = "42") @RequestParam(required = false) Long userId,
            @Parameter(description = "Số trang, bắt đầu từ 0.", example = "0") @RequestParam(required = false) Integer page,
            @Parameter(description = "Số phiên mỗi trang (1 đến 100).", example = "20") @RequestParam(required = false) Integer limit) {
        int size = limit == null ? DEFAULT_LIMIT : limit;
        int pageNo = page == null ? 0 : page;
        if (size < 1 || size > MAX_LIMIT) {
            throw invalid("limit từ 1 đến " + MAX_LIMIT);
        }
        if (pageNo < 0) {
            throw invalid("page không âm");
        }
        if (kind != null && !KINDS.contains(kind)) {
            throw invalid("kind phải là MATCH hoặc DIRECT");
        }
        if (status != null && !STATUSES.contains(status)) {
            throw invalid("status không hợp lệ");
        }
        var params = new MapSqlParameterSource("kind", kind).addValue("status", status).addValue("user", userId);
        List<AdminSessionPageResponse.Item> rows = jdbc.query("SELECT s.*, ua.email AS a_email, ua.display_name AS a_name, ub.email AS b_email, ub.display_name AS b_name FROM "
                        + UNIFIED + "JOIN users ua ON ua.id = s.a_id JOIN users ub ON ub.id = s.b_id " + FILTER
                        + "ORDER BY s.started_at DESC, s.id DESC LIMIT :limit OFFSET :offset",
                new MapSqlParameterSource(params.getValues()).addValue("limit", size + 1).addValue("offset", pageNo * size), (rs, i) -> {
                    Timestamp ended = rs.getTimestamp("ended_at");
                    return new AdminSessionPageResponse.Item(rs.getString("id"), rs.getString("kind"), rs.getString("status"), rs.getString("end_reason"),
                            rs.getString("topic"),
                            new AdminSessionPageResponse.Participant(rs.getLong("a_id"), rs.getString("a_email"), rs.getString("a_name")),
                            new AdminSessionPageResponse.Participant(rs.getLong("b_id"), rs.getString("b_email"), rs.getString("b_name")),
                            rs.getTimestamp("started_at").toInstant(), ended == null ? null : ended.toInstant(), (Integer) rs.getObject("duration_seconds"));
                });
        long total = jdbc.queryForObject("SELECT COUNT(*) FROM " + UNIFIED + FILTER, params, Long.class);
        boolean hasMore = rows.size() > size;
        return new AdminSessionPageResponse(hasMore ? rows.subList(0, size) : rows, pageNo, hasMore, total);
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}

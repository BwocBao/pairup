package com.pairup.admin.feedback;

import com.pairup.admin.feedback.dto.AdminFeedbackPageResponse;
import com.pairup.common.error.ApiException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.sql.Array;
import java.sql.Timestamp;
import java.util.Arrays;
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
 * Góp ý và báo lỗi người dùng gửi từ app (bảng app_feedback), chỉ đọc. Mọi API ở đây yêu cầu role ADMIN (SecurityConfig).
 * Truy vấn đọc thẳng bằng JdbcTemplate: kết quả là các cột rời nối với người gửi, không cần entity.
 */
@Tag(name = "9. Quản trị (admin)", description = "API của web admin, chỉ tài khoản có role ADMIN dùng được: đăng nhập, người dùng, báo cáo, phiên, nhật ký, góp ý, số liệu.")
@RestController
@RequestMapping("/api/admin/feedback")
public class AdminFeedbackController {

    private static final int DEFAULT_LIMIT = 20;
    private static final int MAX_LIMIT = 100;
    private static final Set<String> TYPES = Set.of("SUGGESTION", "BUG");
    private static final Set<String> AREAS = Set.of("LOGIN", "MATCHING", "AI_TUTOR", "CALL", "NOTIFICATION");

    private final NamedParameterJdbcTemplate jdbc;

    public AdminFeedbackController(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Operation(summary = "Xem góp ý và báo lỗi của người dùng", description = """
            **Khi nào gọi:** trang Góp ý của web admin. Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Lọc:** `type` (`SUGGESTION` hoặc `BUG`) và `area` (`LOGIN`, `MATCHING`, `AI_TUTOR`, `CALL`, `NOTIFICATION`: lấy các góp ý có chọn khu vực này); bỏ trống thì không lọc.

            **Kết quả:** `items` **mới nhất ở đầu** kèm người gửi; `hasMore` cho biết còn trang sau. **Phân trang:** trang sau truyền `before` = `id` của góp ý **cuối** trang trước.
            `limit` từ 1 đến 100 (mặc định 20).
            """)
    @ApiResponse(responseCode = "200", description = "Một trang góp ý (có thể rỗng).")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `limit` ngoài 1 đến 100, `type` hoặc `area` sai giá trị.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @GetMapping
    @Transactional(readOnly = true)
    public AdminFeedbackPageResponse list(
            @Parameter(description = "Lọc theo loại: SUGGESTION hoặc BUG.", example = "BUG") @RequestParam(required = false) String type,
            @Parameter(description = "Lọc theo khu vực lỗi.", example = "CALL") @RequestParam(required = false) String area,
            @Parameter(description = "Mã góp ý cuối của trang trước (lấy các mã nhỏ hơn); bỏ trống là trang đầu.", example = "15") @RequestParam(required = false) Long before,
            @Parameter(description = "Số góp ý mỗi trang (1 đến 100).", example = "20") @RequestParam(required = false) Integer limit) {
        int size = limit == null ? DEFAULT_LIMIT : limit;
        if (size < 1 || size > MAX_LIMIT) {
            throw invalid("limit từ 1 đến " + MAX_LIMIT);
        }
        if (type != null && !TYPES.contains(type)) {
            throw invalid("type phải là SUGGESTION hoặc BUG");
        }
        if (area != null && !AREAS.contains(area)) {
            throw invalid("area phải là LOGIN, MATCHING, AI_TUTOR, CALL hoặc NOTIFICATION");
        }
        List<AdminFeedbackPageResponse.Item> rows = jdbc.query("""
                SELECT f.id, f.user_id, u.email, u.display_name, f.type, f.areas, f.rating, f.content, f.screenshot_url, f.created_at
                FROM app_feedback f JOIN users u ON u.id = f.user_id
                WHERE f.id < COALESCE(CAST(:before AS bigint), 9223372036854775807)
                  AND (CAST(:type AS text) IS NULL OR f.type = :type)
                  AND (CAST(:area AS text) IS NULL OR CAST(:area AS text) = ANY(f.areas))
                ORDER BY f.id DESC LIMIT :limit
                """, new MapSqlParameterSource("before", before).addValue("type", type).addValue("area", area).addValue("limit", size + 1), (rs, i) -> {
            Array areas = rs.getArray("areas");
            Timestamp at = rs.getTimestamp("created_at");
            return new AdminFeedbackPageResponse.Item(rs.getLong("id"), rs.getLong("user_id"), rs.getString("email"), rs.getString("display_name"),
                    rs.getString("type"), areas == null ? List.of() : Arrays.asList((String[]) areas.getArray()), (Integer) rs.getObject("rating"),
                    rs.getString("content"), rs.getString("screenshot_url"), at.toInstant());
        });
        boolean hasMore = rows.size() > size;
        return new AdminFeedbackPageResponse(hasMore ? rows.subList(0, size) : rows, hasMore);
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}

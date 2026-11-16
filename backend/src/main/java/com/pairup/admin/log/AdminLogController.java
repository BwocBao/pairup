package com.pairup.admin.log;

import com.pairup.admin.audit.AdminAuditService;
import com.pairup.admin.log.dto.AdminLogPageResponse;
import com.pairup.common.error.ApiException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Nhật ký thao tác của admin (chỉ đọc): ai khóa, mở khóa, xác nhận hay bỏ qua báo cáo, lúc nào, từ IP nào. Mọi API ở đây yêu cầu role ADMIN (SecurityConfig).
 * Dòng nhật ký được ghi cùng giao dịch với thao tác (xem AdminAuditService), nên đây là bản ghi đầy đủ, không sửa, không xóa.
 */
@Tag(name = "9. Quản trị (admin)", description = "API của web admin, chỉ tài khoản có role ADMIN dùng được: đăng nhập, người dùng, báo cáo, phiên, nhật ký, góp ý, số liệu.")
@RestController
@RequestMapping("/api/admin/logs")
public class AdminLogController {

    private static final int DEFAULT_LIMIT = 20;
    private static final int MAX_LIMIT = 100;

    private final AdminAuditService audit;

    public AdminLogController(AdminAuditService audit) {
        this.audit = audit;
    }

    @Operation(summary = "Nhật ký thao tác của admin", description = """
            **Khi nào gọi:** trang Nhật ký của web admin. Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Lọc:** `action` (`BAN_USER`, `UNBAN_USER`, `RESOLVE_REPORT`, `IGNORE_REPORT`, `CREATE_TOPIC`, `UPDATE_TOPIC`, `HIDE_TOPIC`, `SHOW_TOPIC`, `MOVE_TOPIC`, `CREATE_SCENARIO`, `UPDATE_SCENARIO`, `HIDE_SCENARIO`, `SHOW_SCENARIO`); bỏ trống thì lấy mọi hành động.

            **Kết quả:** `items` **mới nhất ở đầu** kèm admin thao tác, đối tượng, lý do và IP; `hasMore` cho biết còn trang sau. **Phân trang:** trang sau truyền `before` = `id`
            của dòng **cuối** trang trước. `limit` từ 1 đến 100 (mặc định 20).
            """)
    @ApiResponse(responseCode = "200", description = "Một trang nhật ký (có thể rỗng).")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `limit` ngoài 1 đến 100 hoặc `action` sai giá trị.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @GetMapping
    @Transactional(readOnly = true)
    public AdminLogPageResponse list(
            @Parameter(description = "Lọc theo hành động.", example = "BAN_USER") @RequestParam(required = false) String action,
            @Parameter(description = "Mã dòng nhật ký cuối của trang trước (lấy các mã nhỏ hơn); bỏ trống là trang đầu.", example = "58") @RequestParam(required = false) Long before,
            @Parameter(description = "Số dòng mỗi trang (1 đến 100).", example = "20") @RequestParam(required = false) Integer limit) {
        int size = limit == null ? DEFAULT_LIMIT : limit;
        if (size < 1 || size > MAX_LIMIT) {
            throw invalid("limit từ 1 đến " + MAX_LIMIT);
        }
        if (action != null && !AdminAuditService.ACTIONS.contains(action)) {
            throw invalid("action không hợp lệ (xem danh sách trong mô tả API)");
        }
        List<AdminAuditService.Entry> rows = audit.list(before, size + 1, action);
        boolean hasMore = rows.size() > size;
        return new AdminLogPageResponse((hasMore ? rows.subList(0, size) : rows).stream().map(AdminLogPageResponse.Entry::from).toList(), hasMore);
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}

package com.pairup.admin.user;

import com.pairup.admin.user.dto.AdminReasonRequest;
import com.pairup.admin.user.dto.AdminUserDetailResponse;
import com.pairup.admin.user.dto.AdminUserPageResponse;
import com.pairup.common.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Quản lý người dùng của web admin. Mọi API ở đây yêu cầu role ADMIN (SecurityConfig). Luồng: xem AdminUserService. */
@Tag(name = "9. Quản trị (admin)", description = "API của web admin, chỉ tài khoản có role ADMIN dùng được: đăng nhập, người dùng, báo cáo, phiên, nhật ký, góp ý, số liệu.")
@RestController
@RequestMapping("/api/admin/users")
public class AdminUserController {

    private final AdminUserService service;

    public AdminUserController(AdminUserService service) {
        this.service = service;
    }

    @Operation(summary = "Tìm và lọc người dùng", description = """
            **Khi nào gọi:** trang Người dùng của web admin. Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Lọc:** `q` khớp một phần email hoặc tên (không phân biệt hoa thường), hoặc đúng mã người dùng nếu là số; `status` (`ACTIVE`, `BANNED`); `role` (`USER`, `ADMIN`).
            Bỏ trống thì không lọc.

            **Kết quả:** `items` **mới tạo nhất ở đầu** (mã lớn trước) kèm `lastLoginAt`; `hasMore` cho biết còn trang sau. **Phân trang:** trang sau truyền `before` = `id`
            của người **cuối** trang trước. `limit` từ 1 đến 100 (mặc định 20).
            """)
    @ApiResponse(responseCode = "200", description = "Một trang người dùng (có thể rỗng).")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `limit` ngoài 1 đến 100, `status` hoặc `role` sai giá trị.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @GetMapping
    public AdminUserPageResponse search(
            @Parameter(description = "Từ khóa tìm theo email, tên hoặc mã người dùng.", example = "nguyen") @RequestParam(required = false) String q,
            @Parameter(description = "Lọc theo trạng thái: ACTIVE hoặc BANNED.", example = "BANNED") @RequestParam(required = false) String status,
            @Parameter(description = "Lọc theo vai trò: USER hoặc ADMIN.", example = "USER") @RequestParam(required = false) String role,
            @Parameter(description = "Mã người dùng cuối của trang trước (lấy các mã nhỏ hơn); bỏ trống là trang đầu.", example = "42") @RequestParam(required = false) Long before,
            @Parameter(description = "Số người mỗi trang (1 đến 100).", example = "20") @RequestParam(required = false) Integer limit) {
        return service.search(q, status, role, before, limit);
    }

    @Operation(summary = "Chi tiết một người dùng", description = """
            **Khi nào gọi:** mở một người dùng trong web admin. Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Kết quả:** hồ sơ (`user`, `goals`, `dailyGoalMinutes`, chuỗi ngày, `levelChangedAt`), `stats` (tổng giây luyện, số buổi ghép, số bạn, số báo cáo nhận về và **số người khác nhau**
            đã báo cáo, số báo cáo đã gửi), `devices` (tên máy, User-Agent, IP lúc đăng nhập, hoạt động gần nhất, còn dùng không) và `ban` (ai khóa, lúc nào, vì sao; chỉ khi đang bị khóa).
            """)
    @ApiResponse(responseCode = "200", description = "Chi tiết người dùng.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có người dùng này.")
    @GetMapping("/{id}")
    public AdminUserDetailResponse detail(@Parameter(description = "Mã người dùng.", example = "42") @PathVariable Long id) {
        return service.detail(id);
    }

    @Operation(summary = "Khóa tài khoản", description = """
            **Khi nào gọi:** nút Khóa trong chi tiết người dùng hoặc khi xử lý báo cáo. Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Gửi:** `reason` (tùy chọn, tối đa 500 ký tự) được ghi vào nhật ký thao tác.

            **Hiệu lực ngay, trọn gói trong một giao dịch:** đổi sang `BANNED`; thu hồi mọi phiên đăng nhập (access token đang cầm bị chặn ngay, mọi kết nối WebSocket bị đóng); rút khỏi hàng đợi ghép cặp;
            kết thúc buổi ghép cặp đang diễn ra (lý do `BANNED`, người kia nhận `SESSION_ENDED`); hủy hoặc kết thúc các cuộc gọi bạn bè đang đổ chuông hoặc đang gọi.

            **Kết quả:** chi tiết người dùng sau khi khóa. Khóa lặp lại vô hại (đã bị khóa thì không làm gì thêm). Không khóa được tài khoản ADMIN (`409 CANNOT_BAN_ADMIN`).
            """)
    @ApiResponse(responseCode = "200", description = "Đã khóa (hoặc đã bị khóa từ trước), trả chi tiết người dùng.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: lý do quá 500 ký tự.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có người dùng này.")
    @ApiResponse(responseCode = "409", description = "`CANNOT_BAN_ADMIN`: đối tượng là tài khoản admin.")
    @PostMapping("/{id}/ban")
    public AdminUserDetailResponse ban(@AuthenticationPrincipal AuthPrincipal principal,
                                       @Parameter(description = "Mã người dùng cần khóa.", example = "42") @PathVariable Long id,
                                       @RequestBody(required = false) AdminReasonRequest request) {
        return service.ban(principal.userId(), id, request == null ? null : request.reason());
    }

    @Operation(summary = "Mở khóa tài khoản", description = """
            **Khi nào gọi:** nút Mở khóa trong chi tiết người dùng. Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Gửi:** `reason` (tùy chọn, tối đa 500 ký tự) ghi vào nhật ký.

            **Kết quả:** đổi về `ACTIVE`, trả chi tiết người dùng. Các phiên đã thu hồi lúc khóa **không** sống lại: người dùng đăng nhập lại bình thường. Mở khóa lặp lại vô hại.
            """)
    @ApiResponse(responseCode = "200", description = "Đã mở khóa (hoặc vốn đang hoạt động), trả chi tiết người dùng.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: lý do quá 500 ký tự.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có người dùng này.")
    @PostMapping("/{id}/unban")
    public AdminUserDetailResponse unban(@AuthenticationPrincipal AuthPrincipal principal,
                                         @Parameter(description = "Mã người dùng cần mở khóa.", example = "42") @PathVariable Long id,
                                         @RequestBody(required = false) AdminReasonRequest request) {
        return service.unban(principal.userId(), id, request == null ? null : request.reason());
    }
}

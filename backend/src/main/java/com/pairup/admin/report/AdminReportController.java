package com.pairup.admin.report;

import com.pairup.admin.report.dto.AdminReportDetailResponse;
import com.pairup.admin.report.dto.AdminReportPageResponse;
import com.pairup.admin.report.dto.AdminReportSummaryResponse;
import com.pairup.admin.report.dto.AdminResolveRequest;
import com.pairup.admin.user.dto.AdminReasonRequest;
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

/** Xử lý báo cáo của web admin. Mọi API ở đây yêu cầu role ADMIN (SecurityConfig). Luồng: xem AdminReportService. */
@Tag(name = "9. Quản trị (admin)", description = "API của web admin, chỉ tài khoản có role ADMIN dùng được: đăng nhập, người dùng, báo cáo, phiên, nhật ký, góp ý, số liệu.")
@RestController
@RequestMapping("/api/admin/reports")
public class AdminReportController {

    private final AdminReportService service;

    public AdminReportController(AdminReportService service) {
        this.service = service;
    }

    @Operation(summary = "Danh sách báo cáo (ưu tiên)", description = """
            **Khi nào gọi:** trang Báo cáo của web admin. Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Lọc:** `status` (`PENDING`, `RESOLVED`, `IGNORED`) và `reason` (`INSULT`, `HARASSMENT`, `SPAM`, `OTHER`); bỏ trống thì không lọc.

            **Thứ tự:** báo cáo CHỜ XỬ LÝ trước, trong đó người bị **nhiều người khác nhau** báo cáo nhất lên đầu, rồi điểm AI cao trước (chưa có điểm xếp sau), rồi cũ trước.
            Báo cáo đã xử lý xếp sau, mới xử lý trước.

            **Phân trang:** `page` bắt đầu từ 0, `limit` từ 1 đến 100 (mặc định 20); `hasMore` và `total` cho biết còn bao nhiêu.
            """)
    @ApiResponse(responseCode = "200", description = "Một trang báo cáo (có thể rỗng).")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `status`, `reason`, `page` hoặc `limit` sai giá trị.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @GetMapping
    public AdminReportPageResponse list(
            @Parameter(description = "Lọc theo trạng thái xử lý.", example = "PENDING") @RequestParam(required = false) String status,
            @Parameter(description = "Lọc theo lý do báo cáo.", example = "HARASSMENT") @RequestParam(required = false) String reason,
            @Parameter(description = "Số trang, bắt đầu từ 0.", example = "0") @RequestParam(required = false) Integer page,
            @Parameter(description = "Số báo cáo mỗi trang (1 đến 100).", example = "20") @RequestParam(required = false) Integer limit) {
        return service.list(status, reason, page, limit);
    }

    @Operation(summary = "Chi tiết báo cáo và đoạn chat", description = """
            **Khi nào gọi:** mở một báo cáo để quyết định. Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Kết quả:** `report` (như một dòng danh sách), `session` (buổi ghép cặp, nếu báo cáo nhắm vào một buổi), `transcript` (đoạn chat giữa hai người, cũ đến mới,
            **chỉ đến lúc gửi báo cáo**, tối đa 200 tin gần nhất; `transcriptTruncated` cho biết có bị cắt không) và `related` (các báo cáo khác nhắm vào cùng người).
            Đây là đường DUY NHẤT admin đọc được tin nhắn: chỉ cuộc trò chuyện đã bị báo cáo.
            """)
    @ApiResponse(responseCode = "200", description = "Chi tiết báo cáo.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có báo cáo này.")
    @GetMapping("/{id}")
    public AdminReportDetailResponse detail(@Parameter(description = "Mã báo cáo.", example = "12") @PathVariable Long id) {
        return service.detail(id);
    }

    @Operation(summary = "Xác nhận vi phạm", description = """
            **Khi nào gọi:** nút Xác nhận vi phạm trong chi tiết báo cáo. Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Gửi (tùy chọn):** `reason` (tối đa 500 ký tự, ghi vào nhật ký) và `banUser` (true thì **khóa luôn** người bị báo cáo trong cùng giao dịch, y như API khóa tài khoản).

            **Kết quả:** báo cáo sau khi xử lý (`RESOLVED`). Chỉ xử lý được báo cáo đang chờ. Ghi nhật ký `RESOLVE_REPORT` (và `BAN_USER` nếu khóa).
            """)
    @ApiResponse(responseCode = "200", description = "Đã xác nhận, trả báo cáo.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: lý do quá 500 ký tự.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có báo cáo này.")
    @ApiResponse(responseCode = "409", description = "`REPORT_ALREADY_HANDLED`: báo cáo đã được xử lý rồi; hoặc `CANNOT_BAN_ADMIN`: kèm khóa nhưng người bị báo cáo là admin (không đổi gì).")
    @PostMapping("/{id}/resolve")
    public AdminReportSummaryResponse resolve(@AuthenticationPrincipal AuthPrincipal principal,
                                              @Parameter(description = "Mã báo cáo.", example = "12") @PathVariable Long id,
                                              @RequestBody(required = false) AdminResolveRequest request) {
        return service.resolve(principal.userId(), id, request == null ? null : request.reason(), request != null && Boolean.TRUE.equals(request.banUser()));
    }

    @Operation(summary = "Bỏ qua báo cáo", description = """
            **Khi nào gọi:** nút Bỏ qua trong chi tiết báo cáo (không vi phạm hoặc không đủ căn cứ). Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Gửi (tùy chọn):** `reason` (tối đa 500 ký tự, ghi vào nhật ký).

            **Kết quả:** báo cáo sau khi xử lý (`IGNORED`). Chỉ xử lý được báo cáo đang chờ. Ghi nhật ký `IGNORE_REPORT`.
            """)
    @ApiResponse(responseCode = "200", description = "Đã bỏ qua, trả báo cáo.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: lý do quá 500 ký tự.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có báo cáo này.")
    @ApiResponse(responseCode = "409", description = "`REPORT_ALREADY_HANDLED`: báo cáo đã được xử lý rồi.")
    @PostMapping("/{id}/ignore")
    public AdminReportSummaryResponse ignore(@AuthenticationPrincipal AuthPrincipal principal,
                                             @Parameter(description = "Mã báo cáo.", example = "12") @PathVariable Long id,
                                             @RequestBody(required = false) AdminReasonRequest request) {
        return service.ignore(principal.userId(), id, request == null ? null : request.reason());
    }
}

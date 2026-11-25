package com.pairup.admin.report;

import com.pairup.admin.report.dto.AdminReportDetailResponse;
import com.pairup.admin.report.dto.AdminReportPageResponse;
import com.pairup.admin.report.dto.AdminReportSummaryResponse;
import com.pairup.admin.report.dto.AdminResolveRequest;
import com.pairup.admin.report.dto.AdminRetriageResponse;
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

    @Operation(summary = "Chấm lại điểm AI của một báo cáo", description = """
            **Khi nào gọi:** nút "Chấm lại" trong chi tiết báo cáo có `aiStatus` là `FAILED` (ml-service lỗi lúc chấm) hoặc `NONE` (gửi khi chưa bật ml-service). Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Kết quả:** báo cáo với `aiStatus = PENDING`; việc chấm chạy nền và `aiStatus` thành `DONE` (có điểm) hoặc `FAILED` (ml-service vẫn lỗi). Không đổi `status` xử lý của báo cáo. Ghi nhật ký `RETRIAGE_REPORT`.
            """)
    @ApiResponse(responseCode = "200", description = "Đã xếp lại việc chấm, trả báo cáo.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có báo cáo này.")
    @ApiResponse(responseCode = "409", description = "`ML_DISABLED`: ml-service đang tắt; `NO_TEXT_TO_SCORE`: báo cáo theo buổi gọi tiếng, không có chat chữ; `AI_NOT_RETRIABLE`: báo cáo đã chấm xong hoặc đang chờ chấm.")
    @PostMapping("/{id}/retriage")
    public AdminReportSummaryResponse retriage(@AuthenticationPrincipal AuthPrincipal principal,
                                               @Parameter(description = "Mã báo cáo.", example = "12") @PathVariable Long id) {
        return service.retriage(principal.userId(), id);
    }

    @Operation(summary = "Chấm lại tất cả báo cáo lỗi và dọn hàng thư chết", description = """
            **Khi nào gọi:** nút "Chấm lại báo cáo lỗi" ở trang Báo cáo, sau khi ml-service đã chạy lại. Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Làm gì:** xếp lại việc chấm cho mọi báo cáo `aiStatus = FAILED` nhắm vào cuộc trò chuyện (tối đa 200 mỗi lần, cũ trước), rồi dọn hàng thư chết `report.triage.dlq` (các việc cũ của chúng đã thừa:
            trạng thái trong CSDL mới là sự thật). Ghi một dòng nhật ký `RETRIAGE_REPORT`.

            **Kết quả:** `requeued` (số báo cáo đã xếp lại, có thể 0) và `deadLettersPurged` (số việc đã dọn; null nếu không hỏi được RabbitMQ, việc xếp lại vẫn thành công).
            """)
    @ApiResponse(responseCode = "200", description = "Đã xếp lại.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @ApiResponse(responseCode = "409", description = "`ML_DISABLED`: ml-service đang tắt (pairup.ml.mode=off).")
    @PostMapping("/retriage-failed")
    public AdminRetriageResponse retriageFailed(@AuthenticationPrincipal AuthPrincipal principal) {
        return service.retriageFailed(principal.userId());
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

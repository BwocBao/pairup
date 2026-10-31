package com.pairup.report.controller;

import com.pairup.common.security.AuthPrincipal;
import com.pairup.report.dto.ReportRequest;
import com.pairup.report.dto.ReportResponse;
import com.pairup.report.service.ReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Báo cáo người dùng. Quản trị viên xử lý báo cáo ở Module 7 (chưa làm); API này chỉ nhận báo cáo vào hàng chờ. */
@Tag(name = "9. Báo cáo người dùng")
@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @Operation(summary = "Báo cáo người dùng", description = """
            **Khi nào gọi:** người dùng bấm "Báo cáo" ở màn kết thúc buổi luyện (gửi `sessionId`) hoặc trong khung chat (gửi `conversationId`). Cần `Authorization: Bearer`.

            Gửi **đúng một** trong `sessionId` và `conversationId`. Người bị báo cáo luôn là **người kia** trong buổi hoặc cuộc trò chuyện đó (server tự xác định, không nhận từ app).
            `reason`: `INSULT` (xúc phạm), `HARASSMENT` (quấy rối), `SPAM` (làm phiền), `OTHER` (khác); `description` là mô tả thêm, không bắt buộc, tối đa 500 ký tự.

            Mỗi người báo cáo một buổi một lần và một cuộc trò chuyện một lần. Báo cáo **không tự chặn** người kia và người kia **không được thông báo**:
            muốn chặn thì gọi thêm `POST /api/conversations/{id}/block`. Báo cáo vào hàng chờ để quản trị viên xem xét. Tối đa 10 báo cáo mỗi giờ.
            """)
    @ApiResponse(responseCode = "201", description = "Đã nhận báo cáo, đang chờ quản trị viên xem xét (`status` = `PENDING`).")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: gửi cả hai hoặc không gửi cái nào trong `sessionId` / `conversationId`, `reason` không hợp lệ, hoặc `description` quá 500 ký tự.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`SESSION_NOT_FOUND` hoặc `NOT_FOUND`: không có buổi / cuộc trò chuyện này, hoặc bạn không thuộc về nó.")
    @ApiResponse(responseCode = "409", description = "`ALREADY_REPORTED`: bạn đã báo cáo buổi / cuộc trò chuyện này rồi.")
    @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`: quá 10 báo cáo trong một giờ.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReportResponse create(@AuthenticationPrincipal AuthPrincipal principal, @RequestBody ReportRequest request) {
        return reportService.create(principal.userId(), request);
    }
}

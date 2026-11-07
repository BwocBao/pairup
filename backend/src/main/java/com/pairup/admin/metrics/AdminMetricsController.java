package com.pairup.admin.metrics;

import com.pairup.admin.metrics.dto.AdminDailyMetricsResponse;
import com.pairup.admin.metrics.dto.AdminMatchingMetricsResponse;
import com.pairup.admin.metrics.dto.AdminOverviewResponse;
import com.pairup.admin.metrics.dto.AdminSafetyMetricsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Số liệu cho trang tổng quan của web admin. Mọi API ở đây yêu cầu role ADMIN (SecurityConfig). Giới hạn của từng số liệu: xem AdminMetricsService. */
@Tag(name = "9. Quản trị (admin)", description = "API của web admin, chỉ tài khoản có role ADMIN dùng được: đăng nhập, người dùng, báo cáo, phiên, nhật ký, góp ý, số liệu.")
@RestController
@RequestMapping("/api/admin/metrics")
public class AdminMetricsController {

    private final AdminMetricsService service;

    public AdminMetricsController(AdminMetricsService service) {
        this.service = service;
    }

    @Operation(summary = "Số liệu tức thời", description = """
            **Khi nào gọi:** trang Tổng quan của web admin, làm mới định kỳ (ví dụ mỗi 30 giây). Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Kết quả:** số người đang online (kết nối WebSocket đang mở, đếm trên máy chủ đang trả lời), số phiên đang chạy (buổi ghép cặp đang diễn ra cộng cuộc gọi bạn bè đang gọi),
            số người đang chờ ghép, số báo cáo chờ xử lý, tổng số tài khoản và số tài khoản bị khóa.
            """)
    @ApiResponse(responseCode = "200", description = "Các số liệu tức thời.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @GetMapping("/overview")
    public AdminOverviewResponse overview() {
        return service.overview();
    }

    @Operation(summary = "Số liệu theo ngày", description = """
            **Khi nào gọi:** biểu đồ theo ngày ở trang Tổng quan. Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Kết quả:** mỗi ngày (giờ Việt Nam) một phần tử, **cũ đến mới**, đủ mọi ngày trong khoảng (ngày trống toàn 0, phần tử cuối là hôm nay): tài khoản mới, người hoạt động,
            số buổi luyện với người và với AI, số phút nói với người và với AI. Số liệu AI hiện bằng 0 (chưa có gia sư AI). `days` từ 1 đến 90 (mặc định 7).
            """)
    @ApiResponse(responseCode = "200", description = "Số liệu từng ngày.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `days` ngoài 1 đến 90.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @GetMapping("/daily")
    public AdminDailyMetricsResponse daily(@Parameter(description = "Số ngày gần nhất tính cả hôm nay (1 đến 90).", example = "7") @RequestParam(required = false) Integer days) {
        return service.daily(days);
    }

    @Operation(summary = "Chất lượng ghép cặp", description = """
            **Khi nào gọi:** khối Ghép cặp ở trang Tổng quan. Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Kết quả** (các buổi bắt đầu trong `days` ngày gần nhất, mặc định 7): tổng số buổi, tỉ lệ thành công (buổi nói được từ 60 giây trở lên), tỉ lệ bấm Next, tỉ lệ rớt mạng,
            thời lượng trung bình và tỉ lệ đánh giá tốt. Tỉ lệ là số từ 0 đến 1, `null` khi chưa có mẫu.

            **Chưa có:** thời gian chờ ghép và tỉ lệ hủy tìm, vì hệ thống chưa lưu sự kiện vào và ra hàng đợi.
            """)
    @ApiResponse(responseCode = "200", description = "Các chỉ số ghép cặp.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `days` ngoài 1 đến 90.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @GetMapping("/matching")
    public AdminMatchingMetricsResponse matching(@Parameter(description = "Số ngày gần nhất (1 đến 90).", example = "7") @RequestParam(required = false) Integer days) {
        return service.matching(days);
    }

    @Operation(summary = "An toàn cộng đồng", description = """
            **Khi nào gọi:** khối An toàn ở trang Tổng quan. Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Kết quả** (trong `days` ngày gần nhất, mặc định 30): số báo cáo theo lý do (`INSULT`, `HARASSMENT`, `SPAM`, `OTHER`), số báo cáo theo trạng thái xử lý
            (`PENDING`, `RESOLVED`, `IGNORED`), và số lần khóa tài khoản mỗi ngày (lấy từ nhật ký thao tác của admin), **cũ đến mới**, đủ mọi ngày.
            """)
    @ApiResponse(responseCode = "200", description = "Các chỉ số an toàn.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `days` ngoài 1 đến 90.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @GetMapping("/safety")
    public AdminSafetyMetricsResponse safety(@Parameter(description = "Số ngày gần nhất tính cả hôm nay (1 đến 90).", example = "30") @RequestParam(required = false) Integer days) {
        return service.safety(days);
    }
}

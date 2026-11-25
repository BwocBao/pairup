package com.pairup.admin.metrics;

import com.pairup.admin.metrics.dto.AdminAiMetricsResponse;
import com.pairup.admin.metrics.dto.AdminDailyMetricsResponse;
import com.pairup.admin.metrics.dto.AdminMatchingMetricsResponse;
import com.pairup.admin.metrics.dto.AdminOverviewResponse;
import com.pairup.admin.metrics.dto.AdminSafetyMetricsResponse;
import com.pairup.admin.metrics.dto.AdminSystemResponse;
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
    private final AdminSystemService system;
    private final AdminAiMetricsService ai;

    public AdminMetricsController(AdminMetricsService service, AdminSystemService system, AdminAiMetricsService ai) {
        this.service = service;
        this.system = system;
        this.ai = ai;
    }

    @Operation(summary = "Sức khỏe máy chủ", description = """
            **Khi nào gọi:** trang Hệ thống của web admin, làm mới định kỳ (ví dụ mỗi 15 đến 30 giây). Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Kết quả** (của MỘT máy chủ backend đang trả lời, tính từ lúc nó khởi động): thời gian đã chạy, bộ nhớ heap, CPU của tiến trình và của máy, số luồng,
            PostgreSQL (có trả lời `SELECT 1` không, mất bao lâu, bể kết nối), Redis (PING), số kết nối WebSocket và số người online, và thống kê yêu cầu HTTP (tổng số, số lỗi 5xx, thời gian trung bình và chậm nhất).
            Số nào không đọc được thì `null`. Lệnh thử PostgreSQL hay Redis lỗi thì `ok = false`, API vẫn trả 200.

            **Hàng đợi việc nền** (`queues`): mỗi hàng đợi RabbitMQ có số việc đang chờ (`waiting`) và số việc ở hàng thư chết (`deadLetters`, việc đã lỗi hết số lần thử). `null` cả danh sách nếu không hỏi được RabbitMQ.
            Với `report.triage`, việc ở hàng thư chết ứng với báo cáo có `aiStatus = FAILED`; chấm lại bằng `POST /api/admin/reports/{id}/retriage` hoặc `POST /api/admin/reports/retriage-failed`.
            """)
    @ApiResponse(responseCode = "200", description = "Tình trạng máy chủ.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @GetMapping("/system")
    public AdminSystemResponse system() {
        return system.system();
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
            số buổi luyện với người và với AI, số phút nói với người và với AI. Số liệu AI lấy từ các buổi luyện với gia sư AI đã kết thúc (xem `/api/admin/metrics/ai` cho độ trễ, lỗi, mô hình). `days` từ 1 đến 90 (mặc định 7).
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

            **Hàng đợi** (các lượt tìm bạn đã kết thúc trong `days` ngày gần nhất, tính theo lúc rời hàng đợi, lấy từ nhật ký hàng đợi `match_queue_log`):
            `searches` (số lượt: được ghép, tự hủy hoặc mất kết nối khi chờ), `avgWaitSeconds` và `p95WaitSeconds` (thời gian chờ của các lượt ĐƯỢC GHÉP),
            `cancelRate` (số lượt tự hủy chia cho `searches`). Lượt bị admin khóa lúc đang chờ và người còn đang chờ không được tính.
            Dữ liệu hàng đợi chỉ có từ khi hệ thống bắt đầu ghi nhật ký này (migration V15), buổi ghép cũ hơn không có thời gian chờ.

            **Theo giờ** (`byHour`): cùng các lượt tìm bạn trên, chia theo giờ trong ngày (giờ Việt Nam, đủ 24 phần tử từ 0 đến 23, gộp mọi ngày của khoảng): số lượt, số lượt được ghép,
            `matchRate` (tỉ lệ tìm được bạn = được ghép chia cho số lượt) và thời gian chờ trung bình của các lượt được ghép.
            """)
    @ApiResponse(responseCode = "200", description = "Các chỉ số ghép cặp.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `days` ngoài 1 đến 90.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @GetMapping("/matching")
    public AdminMatchingMetricsResponse matching(@Parameter(description = "Số ngày gần nhất (1 đến 90).", example = "7") @RequestParam(required = false) Integer days) {
        return service.matching(days);
    }

    @Operation(summary = "Theo dõi gia sư AI", description = """
            **Khi nào gọi:** trang "Gia sư AI" của web admin. Cần `Authorization: Bearer` của tài khoản ADMIN. `days` từ 1 đến 90 (mặc định 7), tính cả hôm nay từ 00:00 giờ Việt Nam.

            **Kết quả:**
            - `sessions`: số buổi (đang chạy, đã kết thúc, tự đóng vì bỏ quên, là tiếp tục buổi cũ), số người học khác nhau, số lượt nói trung bình của buổi đã đóng.
            - `replies`: lời đáp của gia sư: thành công, hỏng, bị ngắt; `errorRate`; độ trễ cả lời đáp và **TTFT** (thời gian tới đoạn chữ đầu) dạng trung bình, p50, p95 (mili giây); tổng token vào và ra; tốc độ sinh (token mỗi giây).
            - `corrections` và `feedbacks`: việc kiểm lỗi từng câu và nhận xét cuối buổi (đều trả JSON): số thành công, hỏng và `failRate`. Hỏng là AI trả sai định dạng hai lần hoặc lỗi hệ thống hết lần thử, nên đây cũng là tỉ lệ JSON không hợp lệ.
            - `hints` và `memory`: gợi ý "tôi nên nói gì" và bộ nhớ gia sư: số lượt gọi mô hình, đúng định dạng (`ok`), sai định dạng (`invalid`), lỗi (`error`), `failRate` và độ trễ; gợi ý có thêm `limited` (số lần xin gợi ý khi buổi đã hết lượt dùng AI). Lấy từ nhật ký gọi mô hình (chỉ có từ khi bảng `ai_call_log` tồn tại).
            - `models`: lời đáp theo nhà cung cấp và mô hình (mô hình dự phòng xuất hiện khi mô hình chính hết hạn mức hoặc lỗi); `promptVersions`: theo phiên bản lời dặn.
            - `quota`: số buổi AI hôm nay, hạn mức mỗi người, số người đã hết hạn mức, và số lượt gọi mô hình hôm nay theo mô hình so với ngân sách ngày (đếm bằng Redis, ngày Thái Bình Dương như Google).

            **Giới hạn:** chưa có circuit breaker (đặc tả định có cùng lớp Ollama dự phòng); câu dưới 3 từ không gọi AI kiểm lỗi nhưng vẫn tính vào số thành công. Tỉ lệ là số từ 0 đến 1, `null` khi chưa có mẫu.
            """)
    @ApiResponse(responseCode = "200", description = "Số liệu gia sư AI.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `days` ngoài 1 đến 90.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @GetMapping("/ai")
    public AdminAiMetricsResponse ai(@Parameter(description = "Số ngày gần nhất tính cả hôm nay (1 đến 90).", example = "7") @RequestParam(required = false) Integer days) {
        return ai.ai(days);
    }

    @Operation(summary = "An toàn cộng đồng", description = """
            **Khi nào gọi:** khối An toàn ở trang Tổng quan. Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Kết quả** (trong `days` ngày gần nhất, mặc định 30): số báo cáo theo lý do (`INSULT`, `HARASSMENT`, `SPAM`, `OTHER`), số báo cáo theo trạng thái xử lý
            (`PENDING`, `RESOLVED`, `IGNORED`), số báo cáo mỗi ngày (`reportsByDay`) và số lần khóa tài khoản mỗi ngày (lấy từ nhật ký thao tác của admin), **cũ đến mới**, đủ mọi ngày.

            **Chấm điểm tự động** (`ai`): kết quả chấm độc hại bằng ml-service cho các báo cáo trong khoảng: số báo cáo đã chấm, đang chờ, lỗi, chưa chấm; số báo cáo bị chấm TOXIC và `toxicReportRate`;
            số tin của người bị báo cáo đã chấm, số tin bị coi là độc hại và `toxicMessageRate`. Đó là tỉ lệ trong các cuộc trò chuyện đã bị báo cáo, KHÔNG phải tỉ lệ độc hại của toàn bộ chat. Chỉ là gợi ý.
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

package com.pairup.admin.scenario;

import com.pairup.admin.scenario.dto.AdminScenarioListResponse;
import com.pairup.admin.scenario.dto.AdminScenarioResponse;
import com.pairup.admin.scenario.dto.CreateScenarioRequest;
import com.pairup.admin.scenario.dto.UpdateScenarioRequest;
import com.pairup.common.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Quản lý kịch bản luyện với gia sư AI trên web admin. Mọi API ở đây yêu cầu role ADMIN (SecurityConfig). Quy tắc: xem AdminScenarioService.
 * App Android không gọi các API này, chỉ đọc bản rút gọn ở {@code GET /api/ai/scenarios}.
 */
@Tag(name = "9. Quản trị (admin)", description = "API của web admin, chỉ tài khoản có role ADMIN dùng được: đăng nhập, người dùng, báo cáo, phiên, nhật ký, góp ý, chủ đề ghép cặp, số liệu.")
@RestController
@RequestMapping("/api/admin/scenarios")
public class AdminScenarioController {

    private final AdminScenarioService service;

    public AdminScenarioController(AdminScenarioService service) {
        this.service = service;
    }

    @Operation(summary = "Danh sách kịch bản luyện AI", description = """
            **Khi nào gọi:** trang Kịch bản AI của web admin. Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Kết quả:** mọi kịch bản, mức khó tăng dần rồi theo tên, **gồm cả kịch bản đã ẩn** (`active = false`), với **đủ các trường** (vai AI, câu mở đầu, mẫu câu...).
            App của người dùng chỉ thấy kịch bản đang hiện và bản rút gọn, qua `GET /api/ai/scenarios`.
            """)
    @ApiResponse(responseCode = "200", description = "Toàn bộ kịch bản.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @GetMapping
    public AdminScenarioListResponse list() {
        return service.list();
    }

    @Operation(summary = "Thêm kịch bản", description = """
            **Khi nào gọi:** nút Thêm kịch bản ở trang Kịch bản AI. Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Gửi:** `id` (3 đến 40 ký tự: chữ thường, số, gạch dưới, bắt đầu bằng chữ cái; **không đổi được sau khi tạo**), `title`, `level` (A1 đến C2), `goals` (1 đến 5 mục tiêu trong
            DAILY, TRAVEL, WORK, EXAM, FUN), `role`, `setting`, `learnerGoal`, `openingLine`, `suggestedPhrases` (3 đến 5 câu), `estimatedMinutes` (dạng `5-10`), và tùy chọn `active`.
            Các trường chữ viết bằng **tiếng Anh** vì được thay vào lời dặn cho gia sư AI.

            Kịch bản mới **hiện ngay** ở app (trừ khi gửi `active = false` để soạn trước rồi hiện sau). Ghi nhật ký `CREATE_SCENARIO`.
            """)
    @ApiResponse(responseCode = "201", description = "Đã thêm, trả kịch bản vừa tạo.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: trường nào đó sai quy tắc (câu báo lỗi nói rõ trường nào).")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @ApiResponse(responseCode = "409", description = "`SCENARIO_ID_EXISTS`: mã này đã có.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AdminScenarioResponse create(@AuthenticationPrincipal AuthPrincipal principal, @RequestBody CreateScenarioRequest request) {
        return service.create(principal.userId(), request);
    }

    @Operation(summary = "Sửa, ẩn hoặc hiện lại kịch bản", description = """
            **Khi nào gọi:** sửa nội dung, hoặc ẩn/hiện kịch bản ở trang Kịch bản AI. Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Gửi:** trường nào đổi trường đó, ít nhất một trường. **Không đổi được mã.** `goals` và `suggestedPhrases` thay **toàn bộ** danh sách cũ. Nội dung sau khi gộp vẫn phải hợp lệ như lúc thêm.
            Đổi `level` chỉ ảnh hưởng buổi luyện bắt đầu sau đó.

            **Ẩn** (`active = false`): kịch bản biến khỏi `GET /api/ai/scenarios` và không bắt đầu buổi mới được; buổi đã có không bị ảnh hưởng. Không có API xóa, vì xóa sẽ để lại mã mồ côi.
            Ghi nhật ký `UPDATE_SCENARIO` (chỉ ghi **tên** các trường đã sửa), `HIDE_SCENARIO` hoặc `SHOW_SCENARIO`, chỉ khi có thay đổi thật.
            """)
    @ApiResponse(responseCode = "200", description = "Kịch bản sau khi sửa.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: không gửi trường nào, hoặc giá trị sai quy tắc.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @ApiResponse(responseCode = "404", description = "`SCENARIO_NOT_FOUND`: không có kịch bản này.")
    @PutMapping("/{id}")
    public AdminScenarioResponse update(@AuthenticationPrincipal AuthPrincipal principal,
                                        @Parameter(description = "Mã kịch bản.", example = "ordering_food") @PathVariable String id,
                                        @RequestBody UpdateScenarioRequest request) {
        return service.update(principal.userId(), id, request);
    }
}

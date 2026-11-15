package com.pairup.admin.topic;

import com.pairup.admin.topic.dto.AdminTopicListResponse;
import com.pairup.admin.topic.dto.AdminTopicResponse;
import com.pairup.admin.topic.dto.CreateTopicRequest;
import com.pairup.admin.topic.dto.MoveTopicRequest;
import com.pairup.admin.topic.dto.UpdateTopicRequest;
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
 * Quản lý chủ đề muốn nói của màn "Luyện với người" trên web admin. Mọi API ở đây yêu cầu role ADMIN (SecurityConfig). Quy tắc: xem AdminTopicService.
 * App Android không gọi các API này, chỉ đọc danh sách đang hiện ở {@code GET /api/topics}.
 */
@Tag(name = "9. Quản trị (admin)", description = "API của web admin, chỉ tài khoản có role ADMIN dùng được: đăng nhập, người dùng, báo cáo, phiên, nhật ký, góp ý, chủ đề ghép cặp, số liệu.")
@RestController
@RequestMapping("/api/admin/topics")
public class AdminTopicController {

    private final AdminTopicService service;

    public AdminTopicController(AdminTopicService service) {
        this.service = service;
    }

    @Operation(summary = "Danh sách chủ đề ghép cặp", description = """
            **Khi nào gọi:** trang Chủ đề của web admin. Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Kết quả:** mọi chủ đề theo thứ tự hiển thị, **gồm cả chủ đề đã ẩn** (`active = false`), kèm `usersCount` (số người đang lưu chủ đề này trong bộ lọc, để cân nhắc trước khi ẩn).
            App của người dùng chỉ thấy các chủ đề đang hiện, qua `GET /api/topics`.
            """)
    @ApiResponse(responseCode = "200", description = "Toàn bộ chủ đề.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @GetMapping
    public AdminTopicListResponse list() {
        return service.list();
    }

    @Operation(summary = "Thêm chủ đề", description = """
            **Khi nào gọi:** nút Thêm chủ đề ở trang Chủ đề. Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Gửi:** `code` (2 đến 30 ký tự: chữ IN HOA, số, dấu gạch dưới, bắt đầu bằng chữ cái; **không đổi được sau khi tạo**), `name` (1 đến 60 ký tự).

            Chủ đề mới nằm **cuối** danh sách và **hiện ngay** ở app của mọi người (lần mở màn Luyện với người kế tiếp). Ghi nhật ký `CREATE_TOPIC`.
            """)
    @ApiResponse(responseCode = "201", description = "Đã thêm, trả chủ đề vừa tạo.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: mã sai định dạng, tên rỗng hoặc quá dài.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @ApiResponse(responseCode = "409", description = "`TOPIC_CODE_EXISTS`: mã này đã có.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AdminTopicResponse create(@AuthenticationPrincipal AuthPrincipal principal, @RequestBody CreateTopicRequest request) {
        return service.create(principal.userId(), request);
    }

    @Operation(summary = "Đổi tên, ẩn hoặc hiện lại chủ đề", description = """
            **Khi nào gọi:** đổi tên, hoặc ẩn/hiện chủ đề ở trang Chủ đề. Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Gửi:** trường nào đổi trường đó, ít nhất một trong `name`, `active`. **Không đổi được mã và thứ tự** (thứ tự dùng API đổi thứ tự).

            **Ẩn** (`active = false`): chủ đề biến khỏi `GET /api/topics` và không chọn thêm được; người đã chọn từ trước vẫn giữ mã trong bộ lọc (vô hại), các buổi cũ vẫn ghi mã này.
            Không có API xóa, vì xóa sẽ để lại mã mồ côi. Ghi nhật ký `UPDATE_TOPIC`, `HIDE_TOPIC` hoặc `SHOW_TOPIC` (chỉ khi có thay đổi thật).
            """)
    @ApiResponse(responseCode = "200", description = "Chủ đề sau khi sửa.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: không gửi trường nào, tên rỗng hoặc quá dài.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @ApiResponse(responseCode = "404", description = "`TOPIC_NOT_FOUND`: không có chủ đề này.")
    @PutMapping("/{code}")
    public AdminTopicResponse update(@AuthenticationPrincipal AuthPrincipal principal,
                                     @Parameter(description = "Mã chủ đề.", example = "TRAVEL") @PathVariable String code,
                                     @RequestBody UpdateTopicRequest request) {
        return service.update(principal.userId(), code, request);
    }

    @Operation(summary = "Đổi thứ tự chủ đề", description = """
            **Khi nào gọi:** nút lên/xuống ở trang Chủ đề. Cần `Authorization: Bearer` của tài khoản ADMIN.

            **Gửi:** `direction` = `UP` (lên một vị trí, hiện sớm hơn) hoặc `DOWN` (xuống một vị trí). Đổi chỗ với chủ đề liền kề (kể cả chủ đề đã ẩn). Ở đầu mà `UP`, hoặc ở cuối mà `DOWN`
            thì không làm gì. Ghi nhật ký `MOVE_TOPIC` khi có đổi chỗ.

            **Kết quả:** cả danh sách theo thứ tự mới (để vẽ lại ngay).
            """)
    @ApiResponse(responseCode = "200", description = "Cả danh sách theo thứ tự mới.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `direction` không phải `UP` hoặc `DOWN`.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "Tài khoản không phải ADMIN.")
    @ApiResponse(responseCode = "404", description = "`TOPIC_NOT_FOUND`: không có chủ đề này.")
    @PostMapping("/{code}/move")
    public AdminTopicListResponse move(@AuthenticationPrincipal AuthPrincipal principal,
                                       @Parameter(description = "Mã chủ đề.", example = "TRAVEL") @PathVariable String code,
                                       @RequestBody MoveTopicRequest request) {
        return service.move(principal.userId(), code, request);
    }
}

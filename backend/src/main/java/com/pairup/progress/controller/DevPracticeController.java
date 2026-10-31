package com.pairup.progress.controller;

import com.pairup.common.security.AuthPrincipal;
import com.pairup.progress.dto.DevPracticeRequest;
import com.pairup.progress.dto.DevPracticeResponse;
import com.pairup.progress.service.DevPracticeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Nhóm Swagger: cùng nhóm "9. Mục tiêu hôm nay" với GoalController (tên nhóm chỉ có một chữ số để sắp đúng thứ tự).
 * Công cụ thử cho giai đoạn phát triển (mặc định TẮT, xem DevPracticeService). Sẽ bị bỏ khi gia sư AI và gọi video thật đã ghi nhận được
 * buổi luyện.
 */
@Tag(name = "9. Mục tiêu hôm nay")
@RestController
@RequestMapping("/api/dev/practice")
public class DevPracticeController {

    private final DevPracticeService dev;

    public DevPracticeController(DevPracticeService dev) {
        this.dev = dev;
    }

    @Operation(summary = "Giả lập vừa luyện xong một buổi (API tạm)", description = """
            **Đây là API TẠM, chỉ để phát triển.** Gia sư AI và gọi video chưa làm nên chưa có buổi luyện thật; API này khai báo "mình vừa luyện xong một buổi",
            và máy chủ xử lý **đúng như buổi thật**: cộng vào mục tiêu hôm nay, tính chuỗi ngày, thêm vào danh sách chi tiết. Máy chủ **tắt mặc định**;
            muốn dùng, đặt `PRACTICE_DEV=true` rồi chạy lại (bản chạy bằng Docker đã bật sẵn). Khi tắt, trả `403 FEATURE_DISABLED`.

            **Gửi:** `kind` = `AI` (kèm `topic`) hoặc `HUMAN` (kèm `peerId`), `seconds` = thời lượng (giây), và tùy chọn `daysAgo` (buổi này đã diễn ra cách đây mấy ngày).
            Mỗi lần gọi là **một buổi riêng**.

            **Thử ba trạng thái:**
            - *Chưa đạt* (`NOT_STARTED`): không gọi gì, hoặc gọi `DELETE /api/dev/practice` để xóa sạch.
            - *Đang đạt* (`IN_PROGRESS`): ví dụ gọi `AI` 240 giây và `HUMAN` 180 giây (mục tiêu mặc định 10 phút = 600 giây).
            - *Đã đạt* (`ACHIEVED`): gọi cho tổng đủ mục tiêu.
            - *Chuỗi ngày*: gọi lần lượt `daysAgo` = 2, 1, 0, mỗi lần đủ mục tiêu thì có chuỗi 3 ngày. Gọi từ ngày cũ đến ngày mới.

            **Nhận:** `counted` (false nếu dưới 30 giây, không được tính) và `today` (giống `GET /api/goals/today`).
            """)
    @ApiResponse(responseCode = "200", description = "Đã xử lý (xem `counted`), kèm mục tiêu hôm nay sau khi cập nhật.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `kind` sai, thiếu `topic` (AI) hoặc `peerId` (HUMAN), `seconds` ngoài 1 đến 7200, hoặc tự luyện với chính mình.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "`FEATURE_DISABLED`: máy chủ chưa bật API tạm này.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có người dùng `peerId` này (hoặc chưa xác nhận email).")
    @PostMapping
    public DevPracticeResponse add(@AuthenticationPrincipal AuthPrincipal principal, @Valid @RequestBody DevPracticeRequest request) {
        return dev.add(principal.userId(), request);
    }

    @Operation(summary = "Xóa sạch dữ liệu luyện tập của mình để thử lại (API tạm)", description = """
            **API TẠM, chỉ để phát triển** (cùng công tắc `PRACTICE_DEV` với API thêm buổi luyện). Xóa toàn bộ buổi luyện, tổng hợp theo ngày, chuỗi và kỷ lục
            **của chính bạn**, để thử lại ba trạng thái từ đầu. Cần `Authorization: Bearer`. Không có nội dung gửi lên và trả về.
            """)
    @ApiResponse(responseCode = "204", description = "Đã xóa.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "403", description = "`FEATURE_DISABLED`: máy chủ chưa bật API tạm này.")
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset(@AuthenticationPrincipal AuthPrincipal principal) {
        dev.reset(principal.userId());
    }
}

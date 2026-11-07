package com.pairup.feedback.controller;

import com.pairup.common.security.AuthPrincipal;
import com.pairup.feedback.dto.FeedbackRequest;
import com.pairup.feedback.dto.FeedbackResponse;
import com.pairup.feedback.dto.ScreenshotResponse;
import com.pairup.feedback.service.FeedbackService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Gửi góp ý và báo lỗi của người đang đăng nhập (id lấy từ token). Luồng: xem FeedbackService.create. */
@Tag(name = "9. Góp ý", description = "Màn \"Gửi góp ý\": góp ý chung và báo lỗi gửi tới nhóm phát triển.")
@RestController
@RequestMapping("/api/feedback")
public class FeedbackController {

    private final FeedbackService feedback;

    public FeedbackController(FeedbackService feedback) {
        this.feedback = feedback;
    }

    @Operation(summary = "Gửi góp ý hoặc báo lỗi", description = """
            **Khi nào gọi:** người dùng bấm "Gửi góp ý" hoặc "Gửi báo lỗi" ở màn Gửi góp ý. Cần `Authorization: Bearer`.

            **Gửi gì:** `type` (`SUGGESTION` cho tab Góp ý, `BUG` cho tab Báo lỗi), `content` (bắt buộc, 1 đến 2000 ký tự), và tùy chọn: `rating` (số sao 1 đến 5 của tab Góp ý)
            và `areas` (các khu vực lỗi đã chọn ở tab Báo lỗi: `LOGIN`, `MATCHING`, `AI_TUTOR`, `CALL`, `NOTIFICATION`, chọn nhiều được).

            **Kết quả:** `201` kèm mã góp ý. Chỉ được lưu lại để nhóm phát triển đọc; không có phản hồi riêng cho người gửi. Mỗi người tối đa 5 lần mỗi giờ
            (quá thì `429 TOO_MANY_REQUESTS`).

            **Ảnh chụp màn hình (không bắt buộc):** góp ý gửi bằng JSON nên chưa kèm ảnh. Có ảnh thì sau khi nhận `id` hãy gọi tiếp `POST /api/feedback/{id}/screenshot`.
            """)
    @ApiResponse(responseCode = "201", description = "Đã ghi góp ý, trả mã góp ý.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `type` sai, `areas` có giá trị lạ hoặc trùng, `rating` ngoài 1 đến 5, hoặc `content` rỗng hoặc quá 2000 ký tự.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`: gửi quá 5 lần trong một giờ.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public FeedbackResponse create(@AuthenticationPrincipal AuthPrincipal principal, @RequestBody FeedbackRequest request) {
        return feedback.create(principal.userId(), request);
    }

    @Operation(summary = "Đính kèm ảnh chụp màn hình vào góp ý", description = """
            **Khi nào gọi:** ngay sau `POST /api/feedback` nếu người dùng có chọn ảnh ở phần "Ảnh chụp màn hình (nếu có)", với `id` vừa nhận. Cần `Authorization: Bearer`.
            Nếu gửi ảnh lỗi thì góp ý đã gửi vẫn còn (chỉ thiếu ảnh), app có thể cho thử lại.

            **Gửi:** `multipart/form-data` với **một phần tên đúng là `file`** chứa ảnh. Chỉ nhận **JPEG hoặc PNG**, tối đa **2 MB**, mỗi cạnh từ 64 đến 4096 điểm ảnh.
            Ảnh chụp màn hình điện thoại thường quá 2 MB nếu để PNG nguyên bản: nên nén bằng `Bitmap.compress(JPEG, 80, ...)` trước khi gửi.

            **Server tự xử lý:** kiểm tra đây thật sự là ảnh (không tin đuôi tên file), thu nhỏ cho cạnh dài tối đa 1600 điểm ảnh (giữ nguyên tỉ lệ, không cắt),
            xóa dữ liệu EXIF rồi lưu lên Cloudinary. Chỉ **chủ góp ý** đính kèm được. Gửi lại cho cùng một góp ý là thay ảnh cũ.

            **Nhận:** `id` và `screenshotUrl`. Nhóm phát triển xem ảnh này ở web admin.

            **Giới hạn:** tối đa 10 ảnh mỗi giờ cho mỗi người.
            """)
    @ApiResponse(responseCode = "200", description = "Đã lưu ảnh. Trả mã góp ý và đường dẫn ảnh.")
    @ApiResponse(responseCode = "400", description = "`INVALID_IMAGE`: không phải ảnh JPEG/PNG hợp lệ, ảnh hỏng, quá nhỏ hoặc quá lớn về kích thước; hoặc thiếu phần `file`.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có góp ý này, hoặc góp ý không phải của người đang gọi.")
    @ApiResponse(responseCode = "413", description = "`PAYLOAD_TOO_LARGE`: tệp quá 2 MB.")
    @ApiResponse(responseCode = "415", description = "Không gửi dạng `multipart/form-data`.")
    @ApiResponse(responseCode = "429", description = "`TOO_MANY_REQUESTS`: gửi quá 10 ảnh trong một giờ.")
    @ApiResponse(responseCode = "502", description = "`SCREENSHOT_UPLOAD_FAILED`: dịch vụ lưu ảnh lỗi. Góp ý giữ nguyên, cho người dùng thử lại.")
    @ApiResponse(responseCode = "503", description = "`STORAGE_UNAVAILABLE`: máy chủ chưa bật chức năng tải ảnh.")
    @PostMapping(path = "/{id}/screenshot", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ScreenshotResponse attachScreenshot(@AuthenticationPrincipal AuthPrincipal principal,
                                               @Parameter(description = "Mã góp ý nhận được khi gửi góp ý.", example = "58") @PathVariable Long id,
                                               @RequestPart("file") MultipartFile file) {
        return feedback.attachScreenshot(principal.userId(), id, file);
    }
}

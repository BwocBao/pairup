package com.pairup.feedback.controller;

import com.pairup.common.security.AuthPrincipal;
import com.pairup.feedback.dto.FeedbackRequest;
import com.pairup.feedback.dto.FeedbackResponse;
import com.pairup.feedback.service.FeedbackService;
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

            **Chưa có:** đính kèm ảnh chụp màn hình (cần API tải ảnh lên). Phần "Ảnh chụp màn hình (nếu có)" của màn hình tạm thời chưa gửi được.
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
}

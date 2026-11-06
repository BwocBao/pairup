package com.pairup.feedback.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Một góp ý hoặc báo lỗi gửi từ màn "Gửi góp ý". */
public record FeedbackRequest(
        @Schema(description = "Loại: `SUGGESTION` (tab Góp ý) hoặc `BUG` (tab Báo lỗi).", allowableValues = {"SUGGESTION", "BUG"},
                requiredMode = Schema.RequiredMode.REQUIRED, example = "BUG")
        String type,
        @Schema(description = "Khu vực lỗi người dùng chọn (nhiều giá trị, tối đa 5, không trùng): `LOGIN` (Đăng nhập), `MATCHING` (Ghép cặp), "
                + "`AI_TUTOR` (Gia sư AI), `CALL` (Âm thanh/Cuộc gọi), `NOTIFICATION` (Thông báo). Bỏ trống hoặc để mảng rỗng nếu không chọn.",
                nullable = true, example = "[\"CALL\", \"NOTIFICATION\"]")
        List<String> areas,
        @Schema(description = "Số sao hài lòng với PairUp, 1 đến 5 (tab Góp ý). Bỏ trống nếu không gửi.", nullable = true, example = "4")
        Integer rating,
        @Schema(description = "Nội dung góp ý hoặc mô tả lỗi, 1 đến 2000 ký tự (khoảng trắng hai đầu bị cắt).",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "Cuộc gọi bị mất tiếng sau khoảng 5 phút.")
        String content) {
}

package com.pairup.admin.feedback.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/** Một trang góp ý và báo lỗi của người dùng. */
public record AdminFeedbackPageResponse(
        @Schema(description = "Các góp ý của trang này, MỚI NHẤT Ở ĐẦU. Rỗng khi chưa có góp ý nào khớp bộ lọc.")
        List<Item> items,
        @Schema(description = "Còn trang sau nữa không. true thì gọi tiếp với `before` = `id` của góp ý CUỐI trang này.", example = "true")
        boolean hasMore) {

    /** Một góp ý hoặc báo lỗi. */
    public record Item(
            @Schema(description = "Mã góp ý.", example = "15")
            Long id,
            @Schema(description = "Mã người gửi.", example = "42")
            Long userId,
            @Schema(description = "Email người gửi.", example = "an.nguyen@gmail.com")
            String userEmail,
            @Schema(description = "Tên người gửi.", example = "Nguyễn An")
            String userName,
            @Schema(description = "Loại: `SUGGESTION` (góp ý) hoặc `BUG` (báo lỗi).", allowableValues = {"SUGGESTION", "BUG"}, example = "BUG")
            String type,
            @Schema(description = "Các khu vực lỗi người dùng chọn: `LOGIN`, `MATCHING`, `AI_TUTOR`, `CALL`, `NOTIFICATION`. Có thể rỗng.", example = "[\"CALL\"]")
            List<String> areas,
            @Schema(description = "Số sao hài lòng từ 1 đến 5 (chỉ có ở góp ý); null nếu không chấm.", nullable = true, example = "4")
            Integer rating,
            @Schema(description = "Nội dung người dùng viết.", example = "Cuộc gọi bị rớt khi đổi mạng")
            String content,
            @Schema(description = "Đường dẫn ảnh chụp màn hình; null nếu không có.", nullable = true, example = "https://res.cloudinary.com/demo/shots/15.png")
            String screenshotUrl,
            @Schema(description = "Lúc gửi (UTC).", example = "2026-11-06T09:00:00Z")
            Instant createdAt) {
    }
}

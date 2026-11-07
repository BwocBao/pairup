package com.pairup.feedback.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Kết quả đính kèm ảnh chụp màn hình vào một góp ý. */
public record ScreenshotResponse(
        @Schema(description = "Mã góp ý đã được đính kèm ảnh.", example = "58")
        Long id,
        @Schema(description = "Đường dẫn ảnh chụp màn hình đã lưu (app tải ảnh trực tiếp từ đây). Đường dẫn đổi sau mỗi lần tải để không dính ảnh cũ trong bộ nhớ đệm.",
                example = "https://res.cloudinary.com/demo/image/upload/v1730000000/pairup/feedback/58.jpg")
        String screenshotUrl) {
}

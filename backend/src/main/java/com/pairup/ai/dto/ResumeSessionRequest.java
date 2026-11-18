package com.pairup.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Tiếp tục một buổi luyện cũ. Cả body là tùy chọn. */
public record ResumeSessionRequest(
        @Schema(description = "Cách sửa lỗi cho buổi tiếp tục: `IMMEDIATE` hoặc `END`. Bỏ trống = giữ cách của buổi cũ.", nullable = true, example = "END")
        String correctionMode) {
}

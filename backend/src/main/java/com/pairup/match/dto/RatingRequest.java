package com.pairup.match.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Đánh giá người kia sau buổi luyện: 1 (👍) hoặc -1 (👎). */
public record RatingRequest(
        @Schema(description = "1 là 👍 (buổi luyện tốt), -1 là 👎. Giá trị khác bị từ chối.", allowableValues = {"1", "-1"}, example = "1")
        Integer rating) {
}

package com.pairup.match.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Một chủ đề muốn nói ở màn "Luyện với người". */
public record TopicResponse(
        @Schema(description = "Mã chủ đề (dùng khi lưu bộ lọc và so với `topic` của buổi luyện). Không đổi sau khi tạo.", example = "TRAVEL")
        String code,
        @Schema(description = "Tên hiển thị tiếng Việt.", example = "Du lịch")
        String name) {
}

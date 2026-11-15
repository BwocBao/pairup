package com.pairup.admin.topic.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Thêm một chủ đề mới. Chủ đề mới nằm cuối danh sách và hiện ngay ở app. */
public record CreateTopicRequest(
        @Schema(description = "Mã chủ đề: 2 đến 30 ký tự, chữ IN HOA, số và dấu gạch dưới, bắt đầu bằng chữ cái. KHÔNG đổi được sau khi tạo.", example = "COOKING")
        String code,
        @Schema(description = "Tên hiển thị tiếng Việt (1 đến 60 ký tự).", example = "Nấu ăn")
        String name) {
}

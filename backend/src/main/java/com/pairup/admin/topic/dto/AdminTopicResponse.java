package com.pairup.admin.topic.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Một chủ đề muốn nói ở màn "Luyện với người", theo cách nhìn của admin (có cả chủ đề đã ẩn). */
public record AdminTopicResponse(
        @Schema(description = "Mã chủ đề: khóa, KHÔNG đổi sau khi tạo.", example = "TRAVEL")
        String code,
        @Schema(description = "Tên hiển thị tiếng Việt.", example = "Du lịch")
        String name,
        @Schema(description = "Thứ tự hiển thị (1, 2, 3...; nhỏ trước). Đổi bằng API đổi thứ tự, không sửa trực tiếp.", example = "3")
        int sortOrder,
        @Schema(description = "`true` = đang hiện ở app; `false` = đã ẩn (app không hiện, không chọn thêm được).", example = "true")
        boolean active,
        @Schema(description = "Số người dùng đang lưu chủ đề này trong bộ lọc ghép cặp (để cân nhắc trước khi ẩn).", example = "12")
        long usersCount) {
}

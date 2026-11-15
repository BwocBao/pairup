package com.pairup.admin.topic.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Toàn bộ chủ đề (kể cả đã ẩn), theo thứ tự hiển thị. */
public record AdminTopicListResponse(
        @Schema(description = "Mọi chủ đề, theo thứ tự hiển thị (nhỏ trước), gồm cả chủ đề đã ẩn.")
        List<AdminTopicResponse> items) {
}

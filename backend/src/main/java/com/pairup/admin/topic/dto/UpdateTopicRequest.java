package com.pairup.admin.topic.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Sửa một chủ đề: gửi trường nào đổi trường đó, phải gửi ít nhất một trường. Không đổi được mã và thứ tự (thứ tự dùng API đổi thứ tự). */
public record UpdateTopicRequest(
        @Schema(description = "Tên hiển thị mới (1 đến 60 ký tự).", nullable = true, example = "Du lịch và khám phá")
        String name,
        @Schema(description = "`false` = ẩn chủ đề; `true` = hiện lại.", nullable = true, example = "false")
        Boolean active) {
}

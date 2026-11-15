package com.pairup.admin.topic.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Dời một chủ đề lên hoặc xuống một vị trí trong danh sách. */
public record MoveTopicRequest(
        @Schema(description = "`UP` (lên một vị trí, hiện sớm hơn) hoặc `DOWN` (xuống một vị trí).", allowableValues = {"UP", "DOWN"}, example = "UP")
        String direction) {
}

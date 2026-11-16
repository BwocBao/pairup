package com.pairup.admin.scenario.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Toàn bộ kịch bản (kể cả đã ẩn), theo mức khó rồi theo tên. */
public record AdminScenarioListResponse(
        @Schema(description = "Mọi kịch bản, mức khó tăng dần rồi theo tên, gồm cả kịch bản đã ẩn.")
        List<AdminScenarioResponse> items) {
}

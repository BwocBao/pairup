package com.pairup.progress.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/** Hành trình trình độ của người dùng (tab "Tất cả" của màn Tiến bộ). */
public record LevelHistoryResponse(
        @Schema(description = "Trình độ hiện tại (A1, A2, B1, B2, C1, C2).", example = "B2")
        String currentLevel,
        @Schema(description = "Lúc đổi trình độ gần nhất (lúc đăng ký nếu chưa được nâng lần nào). Cũng là mốc bắt đầu tính tiến độ lên trình độ kế tiếp.",
                example = "2026-10-20T08:15:00Z")
        Instant changedAt,
        @Schema(description = "Các bước của hành trình, CŨ NHẤT Ở ĐẦU: bước đầu là trình độ lúc đăng ký, các bước sau là những lần được nâng. "
                + "Luôn có ít nhất một phần tử.")
        List<LevelHistoryEntryResponse> entries) {
}

package com.pairup.progress.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;

/** Một cột của biểu đồ: số giây đã nói trong một ngày. */
public record ProgressDayResponse(
        @Schema(description = "Ngày (giờ Việt Nam).", example = "2026-11-05")
        LocalDate date,
        @Schema(description = "Số giây nói với AI trong ngày.", example = "300")
        int secondsAi,
        @Schema(description = "Số giây nói với người trong ngày.", example = "480")
        int secondsHuman,
        @Schema(description = "Ngày này đã đạt mục tiêu chưa (để tô màu cột).", example = "true")
        boolean goalReached) {
}

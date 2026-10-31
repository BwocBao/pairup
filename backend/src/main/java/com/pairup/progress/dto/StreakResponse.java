package com.pairup.progress.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Chuỗi ngày luyện (mỗi ngày đạt mục tiêu được một ngày liên tiếp). */
public record StreakResponse(
        @Schema(description = "Số ngày liên tiếp đang giữ. Nếu hôm qua không đạt mục tiêu và hôm nay cũng chưa đạt thì chuỗi đã đứt và là 0. "
                + "Đã tính cả hôm nay nếu hôm nay đã đạt.", example = "12")
        int current,
        @Schema(description = "Kỷ lục: chuỗi dài nhất từ trước tới nay.", example = "15")
        int best,
        @Schema(description = "true nếu chuỗi đang có (current > 0) nhưng hôm nay CHƯA đạt mục tiêu: sẽ mất nếu không luyện đủ trước 24:00. "
                + "Dùng để hiện dòng cảnh báo \"Chuỗi 12 ngày sẽ mất nếu bạn không luyện trước 24:00 hôm nay\".", example = "true")
        boolean atRisk) {
}

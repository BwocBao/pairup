package com.pairup.match.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Sự kiện đẩy xuống app ở kênh riêng /user/queue/match (xem docs/websocket.md mục 13). Hiện chỉ có MATCH_FOUND. */
public record MatchEvent(
        @Schema(description = "Loại sự kiện: MATCH_FOUND (đã tìm được người, vào phòng gọi ngay).", allowableValues = {"MATCH_FOUND"}, example = "MATCH_FOUND")
        String type,
        @Schema(description = "Buổi vừa được ghép, kèm thông tin vào phòng gọi của BẠN.")
        MatchSessionResponse session) {
}

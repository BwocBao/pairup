package com.pairup.match.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Bộ lọc ghép cặp của người dùng. */
public record MatchPreferencesResponse(
        @Schema(description = "Chấp nhận người CÙNG bậc (bậc = nhóm A, B, C; mỗi bậc gồm hai mức, ví dụ B1 và B2 cùng bậc B).", example = "true")
        boolean matchSame,
        @Schema(description = "Chấp nhận người ở bậc THẤP hơn.", example = "false")
        boolean matchLower,
        @Schema(description = "Chấp nhận người ở bậc CAO hơn.", example = "false")
        boolean matchHigher,
        @Schema(description = "Chủ đề muốn nói (mã trong GET /api/topics). Rỗng = chủ đề nào cũng được.", example = "[\"TRAVEL\", \"FOOD\"]")
        List<String> topics) {
}

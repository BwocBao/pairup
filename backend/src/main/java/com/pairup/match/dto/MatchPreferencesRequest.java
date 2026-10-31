package com.pairup.match.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * Sửa bộ lọc ghép cặp, từng phần: trường nào không gửi (null) thì giữ nguyên. Ít nhất một trong ba cờ trình độ phải bật sau khi sửa;
 * tối đa 5 chủ đề, đều phải có trong GET /api/topics.
 */
public record MatchPreferencesRequest(
        @Schema(description = "Chấp nhận người cùng bậc. Không gửi thì giữ nguyên.", nullable = true, example = "true")
        Boolean matchSame,
        @Schema(description = "Chấp nhận người bậc thấp hơn. Không gửi thì giữ nguyên.", nullable = true, example = "false")
        Boolean matchLower,
        @Schema(description = "Chấp nhận người bậc cao hơn. Không gửi thì giữ nguyên.", nullable = true, example = "true")
        Boolean matchHigher,
        @Schema(description = "Chủ đề muốn nói, tối đa 5; mảng rỗng để bỏ giới hạn. Không gửi thì giữ nguyên.", nullable = true, example = "[\"TRAVEL\"]")
        List<String> topics) {
}

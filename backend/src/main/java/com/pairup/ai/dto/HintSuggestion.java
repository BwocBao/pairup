package com.pairup.ai.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Một câu gợi ý "tôi nên nói gì": {@code text} (câu tiếng Anh nên nói) và {@code noteVi} (ghi chú rất ngắn bằng tiếng Việt khi nào dùng; không có với gợi ý lấy từ kịch bản). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record HintSuggestion(String text, String noteVi) {
}

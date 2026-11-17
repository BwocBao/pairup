package com.pairup.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Kết quả bắt đầu buổi luyện: thông tin buổi, câu AI nói trước, mẫu câu gợi ý và số lượt còn lại hôm nay. */
public record StartedSessionResponse(
        @Schema(description = "Buổi vừa bắt đầu (`status = ACTIVE`). Giữ `session.id` để kết thúc buổi và gửi các lượt nói.")
        AiSessionResponse session,
        @Schema(description = "Câu gia sư AI nói trước (tiếng Anh). App hiện (và đọc) câu này khi vào buổi luyện.", example = "Hello! Welcome. What would you like to order?")
        String openingLine,
        @Schema(description = "Các mẫu câu gợi ý hiện cho người học (nút \"Tôi nên nói gì?\").")
        List<String> suggestedPhrases,
        @Schema(description = "Số buổi luyện AI còn lại trong hôm nay (tính theo giờ Việt Nam, đã trừ buổi vừa bắt đầu).", example = "4")
        int remainingToday) {
}

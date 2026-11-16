package com.pairup.admin.scenario.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Thêm một kịch bản mới: gửi đủ các trường (trừ `active` có thể bỏ, mặc định hiện ngay). */
public record CreateScenarioRequest(
        @Schema(description = "Mã kịch bản: 3 đến 40 ký tự, chữ thường, số và dấu gạch dưới, bắt đầu bằng chữ cái. KHÔNG đổi được sau khi tạo.", example = "booking_a_taxi")
        String id,
        @Schema(description = "Tên hiển thị tiếng Anh (1 đến 80 ký tự).", example = "Booking a taxi")
        String title,
        @Schema(description = "Mức khó: A1, A2, B1, B2, C1 hoặc C2.", example = "A2")
        String level,
        @Schema(description = "1 đến 5 mục tiêu khác nhau, chọn trong DAILY, TRAVEL, WORK, EXAM, FUN.", example = "[\"DAILY\", \"TRAVEL\"]")
        List<String> goals,
        @Schema(description = "Vai gia sư AI đóng, tiếng Anh (1 đến 120 ký tự).", example = "a taxi driver")
        String role,
        @Schema(description = "Bối cảnh, tiếng Anh (1 đến 1000 ký tự).", example = "The learner needs a taxi to get to the airport.")
        String setting,
        @Schema(description = "Điều người học cần làm được, tiếng Anh (1 đến 500 ký tự).", example = "Say where you want to go and ask about the price.")
        String learnerGoal,
        @Schema(description = "Câu AI nói trước, tiếng Anh (1 đến 500 ký tự).", example = "Hello! Where would you like to go?")
        String openingLine,
        @Schema(description = "3 đến 5 mẫu câu gợi ý, mỗi câu 1 đến 120 ký tự.", example = "[\"To the airport, please.\", \"How much will it cost?\", \"Please stop here.\"]")
        List<String> suggestedPhrases,
        @Schema(description = "Thời lượng dự kiến dạng \"thấp-cao\" phút, ví dụ 5-10 (thấp không lớn hơn cao, tối đa 60).", example = "3-5")
        String estimatedMinutes,
        @Schema(description = "`false` = tạo ở trạng thái ẩn (chưa hiện ở app). Bỏ trống = hiện ngay.", nullable = true, example = "true")
        Boolean active) {
}

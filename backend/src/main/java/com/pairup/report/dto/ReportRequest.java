package com.pairup.report.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/** Báo cáo một người dùng. Chọn ĐÚNG MỘT trong hai nơi xảy ra vi phạm: một buổi ghép cặp (`sessionId`) hoặc một cuộc trò chuyện (`conversationId`). */
public record ReportRequest(
        @Schema(description = "Mã buổi luyện ghép cặp (từ màn kết thúc buổi hoặc `session.sessionId`). Người bị báo cáo là NGƯỜI KIA trong buổi. "
                + "Không gửi cùng `conversationId`.", nullable = true, example = "3f2a9c1e-4b7d-4e0f-8a1b-2c3d4e5f6a7b")
        UUID sessionId,
        @Schema(description = "Mã cuộc trò chuyện (từ khung chat). Người bị báo cáo là NGƯỜI KIA trong cuộc trò chuyện. Không gửi cùng `sessionId`.",
                nullable = true, example = "12")
        Long conversationId,
        @Schema(description = "Lý do: INSULT (xúc phạm), HARASSMENT (quấy rối), SPAM (làm phiền, quảng cáo), OTHER (khác).",
                allowableValues = {"INSULT", "HARASSMENT", "SPAM", "OTHER"}, example = "HARASSMENT")
        String reason,
        @Schema(description = "Mô tả thêm (không bắt buộc, tối đa 500 ký tự). Khoảng trắng hai đầu được cắt bỏ; chuỗi rỗng coi như không có.",
                nullable = true, example = "Người này liên tục nhắn tin làm phiền sau khi mình đã từ chối.")
        String description) {
}

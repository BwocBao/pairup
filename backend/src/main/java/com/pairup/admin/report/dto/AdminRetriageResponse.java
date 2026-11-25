package com.pairup.admin.report.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Kết quả "chấm lại tất cả báo cáo lỗi". */
public record AdminRetriageResponse(
        @Schema(description = "Số báo cáo đã xếp lại để chấm (ai_status chuyển FAILED sang PENDING). Tối đa 200 mỗi lần; còn nữa thì bấm lại.", example = "3")
        int requeued,
        @Schema(description = "Số việc đã dọn khỏi hàng thư chết `report.triage.dlq` (các việc cũ của những báo cáo vừa xếp lại, vô ích nếu để lại). Null nếu không hỏi được RabbitMQ.", nullable = true, example = "3")
        Integer deadLettersPurged) {
}

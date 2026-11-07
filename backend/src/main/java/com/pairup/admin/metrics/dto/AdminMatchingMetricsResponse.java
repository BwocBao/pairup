package com.pairup.admin.metrics.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Chất lượng ghép cặp trong N ngày gần nhất. Các tỉ lệ là số từ 0 đến 1; null khi chưa có mẫu để tính. */
public record AdminMatchingMetricsResponse(
        @Schema(description = "Số ngày gần nhất được tính (tính từ lúc bắt đầu buổi).", example = "7")
        int days,
        @Schema(description = "Tổng số buổi ghép cặp trong khoảng (kể cả đang diễn ra).", example = "120")
        long sessions,
        @Schema(description = "Số buổi đã kết thúc trong khoảng.", example = "118")
        long endedSessions,
        @Schema(description = "Tỉ lệ ghép THÀNH CÔNG: số buổi đã kết thúc mà hai người nói chuyện được từ 60 giây trở lên chia cho số buổi đã kết thúc. Null nếu chưa có buổi nào kết thúc.",
                nullable = true, example = "0.62")
        Double successRate,
        @Schema(description = "Tỉ lệ bấm Next: buổi kết thúc vì một bên bấm Next chia cho số buổi đã kết thúc. Null nếu chưa có buổi nào kết thúc.", nullable = true, example = "0.31")
        Double nextRate,
        @Schema(description = "Tỉ lệ rớt mạng: buổi kết thúc vì mất kết nối chia cho số buổi đã kết thúc. Null nếu chưa có buổi nào kết thúc.", nullable = true, example = "0.04")
        Double disconnectRate,
        @Schema(description = "Thời lượng nói chuyện trung bình (giây) của các buổi đã kết thúc có vào phòng gọi. Null nếu chưa có.", nullable = true, example = "185.5")
        Double avgDurationSeconds,
        @Schema(description = "Tỉ lệ đánh giá tốt: số đánh giá +1 chia cho tổng số đánh giá (+1 và -1) của người dùng. Null nếu chưa ai đánh giá.", nullable = true, example = "0.8")
        Double positiveRatingRate) {
}

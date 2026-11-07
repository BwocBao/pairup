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
        Double positiveRatingRate,
        @Schema(description = "Số lượt TÌM BẠN đã kết thúc trong khoảng (tính theo lúc rời hàng đợi): được ghép, tự hủy hoặc mất kết nối khi chờ. Mỗi người trong một cặp tính một lượt. Không tính lượt bị admin khóa lúc đang chờ, và không tính người còn đang chờ.",
                example = "240")
        long searches,
        @Schema(description = "Thời gian CHỜ GHÉP trung bình (giây) của các lượt tìm đã được ghép, tính từ lúc vào hàng đợi đến lúc được ghép. Null nếu chưa có lượt nào được ghép.", nullable = true, example = "12.4")
        Double avgWaitSeconds,
        @Schema(description = "Thời gian chờ ghép p95 (giây): 95% lượt được ghép chờ không quá mức này. Null nếu chưa có lượt nào được ghép.", nullable = true, example = "41.0")
        Double p95WaitSeconds,
        @Schema(description = "Tỉ lệ HỦY TÌM: số lượt tự bấm hủy chia cho số lượt tìm đã kết thúc (`searches`). Null nếu chưa có lượt nào.", nullable = true, example = "0.18")
        Double cancelRate) {
}

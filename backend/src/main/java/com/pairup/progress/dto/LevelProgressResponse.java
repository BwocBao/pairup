package com.pairup.progress.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** Tiến độ lên trình độ kế tiếp ("B1 → B2, 60%" kèm từng điều kiện). */
public record LevelProgressResponse(
        @Schema(description = "Trình độ hiện tại (A1, A2, B1, B2, C1, C2).", example = "B1")
        String currentLevel,
        @Schema(description = "Trình độ kế tiếp; null nếu đã ở mức cao nhất (C2).", nullable = true, example = "B2")
        String nextLevel,
        @Schema(description = "Mốc bắt đầu tính (lần đổi trình độ gần nhất, hoặc lúc đăng ký): số phút và chuỗi ngày chỉ tính từ ngày này.",
                example = "2026-10-20T08:15:00Z")
        Instant since,
        @Schema(description = "Tiến độ chung, 0 đến 100: trung bình mức hoàn thành của ba điều kiện (mỗi điều kiện tối đa 100). "
                + "Điều kiện chưa tính được (`available = false`) vẫn được tính là 0. Đã ở C2 thì là 100.", example = "47")
        int percent,
        @Schema(description = "Điều kiện 1: số PHÚT nói tích lũy (với người và với AI) kể từ `since`, mỗi ngày tính tối đa 60 phút. "
                + "null nếu đã ở C2.", nullable = true)
        LevelConditionResponse minutes,
        @Schema(description = "Điều kiện 2: chuỗi ngày đạt mục tiêu DÀI NHẤT kể từ `since`, tính bằng NGÀY (cần ít nhất `required` ngày liên tiếp). "
                + "null nếu đã ở C2.", nullable = true)
        LevelConditionResponse streak,
        @Schema(description = "Điều kiện 3: điểm trung bình (0 đến 100) của các buổi luyện AI gần nhất do AI chấm. Hiện `available = false` vì chưa có gia sư AI. "
                + "null nếu đã ở C2.", nullable = true)
        LevelConditionResponse score) {
}

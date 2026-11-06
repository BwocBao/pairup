package com.pairup.progress.controller;

import com.pairup.common.security.AuthPrincipal;
import com.pairup.progress.dto.LevelHistoryResponse;
import com.pairup.progress.service.LevelHistoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Hành trình trình độ của chính người đang đăng nhập (id lấy từ token). Luồng: xem LevelHistoryService. */
@Tag(name = "9. Tiến bộ và lịch sử",
        description = "Màn Tiến bộ (chuỗi ngày, số phút theo tuần/tháng, tiến độ lên trình độ), hành trình trình độ và lịch sử các buổi luyện với người.")
@RestController
@RequestMapping("/api/users/me/level-history")
public class LevelHistoryController {

    private final LevelHistoryService levelHistory;

    public LevelHistoryController(LevelHistoryService levelHistory) {
        this.levelHistory = levelHistory;
    }

    @Operation(summary = "Hành trình trình độ (A2 → B1 → B2 kèm ngày)", description = """
            **Khi nào gọi:** mở tab "Tất cả" của màn Tiến bộ để vẽ hành trình trình độ. Cần `Authorization: Bearer`.

            **Kết quả:** `currentLevel` (trình độ hiện tại), `changedAt` (lần đổi gần nhất) và `entries`: các bước **cũ nhất ở đầu**.
            Bước đầu có `fromLevel = null` và `reason = INITIAL` (trình độ chọn lúc đăng ký); mỗi lần được hệ thống tự nâng thêm một bước `AUTO`.
            Luôn có ít nhất một bước.

            Người dùng **không tự đổi trình độ được**: trình độ chỉ đi lên khi đủ điều kiện (xem `GET /api/progress`).
            """)
    @ApiResponse(responseCode = "200", description = "Hành trình trình độ.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @GetMapping
    public LevelHistoryResponse get(@AuthenticationPrincipal AuthPrincipal principal) {
        return levelHistory.of(principal.userId());
    }
}

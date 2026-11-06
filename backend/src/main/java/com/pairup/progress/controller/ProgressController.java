package com.pairup.progress.controller;

import com.pairup.common.security.AuthPrincipal;
import com.pairup.progress.dto.ProgressResponse;
import com.pairup.progress.service.ProgressService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Màn Tiến bộ của chính người đang đăng nhập (id lấy từ token). Luồng: xem ProgressService.progress. */
@Tag(name = "9. Tiến bộ và lịch sử",
        description = "Màn Tiến bộ (chuỗi ngày, số phút theo tuần/tháng, tiến độ lên trình độ), hành trình trình độ và lịch sử các buổi luyện với người.")
@RestController
@RequestMapping("/api/progress")
public class ProgressController {

    private final ProgressService progress;

    public ProgressController(ProgressService progress) {
        this.progress = progress;
    }

    @Operation(summary = "Màn Tiến bộ: chuỗi ngày, số phút theo tuần/tháng, biểu đồ, tiến độ lên trình độ", description = """
            **Khi nào gọi:** mở màn Tiến bộ (và tải lại khi quay về màn). Cần `Authorization: Bearer`.

            - `streak`: chuỗi ngày luyện (giống `GET /api/goals/today`): `current`, `best`, `atRisk`.
            - `today`: mục tiêu hôm nay: `state` (`NOT_STARTED`, `IN_PROGRESS`, `ACHIEVED`), `goalMinutes`, `doneSeconds`.
            - `totals`: **giây** đã nói tuần này (từ thứ Hai), tháng này (từ mùng 1) và từ trước đến nay (kèm tách AI / người). App tự đổi sang phút hoặc giờ.
            - `chart`: mỗi ngày một cột, **cũ nhất ở đầu**, đủ `days` ngày kết thúc ở hôm nay (ngày không luyện có 0 giây). Mỗi cột có `secondsAi`,
              `secondsHuman` và `goalReached` để tô màu.
            - `level`: tiến độ lên trình độ kế tiếp (ví dụ B1 → B2, 60%). Ba điều kiện, tất cả cùng đạt thì được nâng một mức: `minutes` (số phút nói tích lũy,
              mỗi ngày tính tối đa 60 phút), `streak` (chuỗi ngày đạt mục tiêu dài nhất, cần liên tiếp 7 ngày) và `score` (điểm AI trung bình; hiện `available = false` vì chưa có gia sư AI,
              app nên hiện "sắp có"). Chỉ tính kể từ lần đổi trình độ gần nhất. `percent` là trung bình ba điều kiện. Ở mức cao nhất (C2): `nextLevel = null`,
              `percent = 100`, ba điều kiện là `null`.

            **Chưa có:** "thay đổi kỹ năng" (ngữ pháp, từ vựng, độ trôi chảy) vì đó là điểm do gia sư AI chấm; sẽ thêm cùng gia sư AI.

            `days` là số cột của biểu đồ, từ 1 đến 90 (mặc định 7); ngoài khoảng đó trả `400 VALIDATION_ERROR`. Ngày tính theo giờ Việt Nam.
            """)
    @ApiResponse(responseCode = "200", description = "Dữ liệu màn Tiến bộ.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `days` không nằm trong khoảng 1 đến 90.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @GetMapping
    public ProgressResponse get(@AuthenticationPrincipal AuthPrincipal principal,
                                @Parameter(description = "Số ngày của biểu đồ (1 đến 90).", example = "7")
                                @RequestParam(defaultValue = "" + ProgressService.DEFAULT_CHART_DAYS) int days) {
        return progress.progress(principal.userId(), days);
    }
}

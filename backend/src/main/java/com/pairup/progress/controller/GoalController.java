package com.pairup.progress.controller;

import com.pairup.common.security.AuthPrincipal;
import com.pairup.progress.dto.GoalTodayResponse;
import com.pairup.progress.service.GoalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * API "Mục tiêu hôm nay". Phần ghi nhận phút luyện KHÔNG nằm ở đây: gia sư AI, ghép cặp và gọi cho bạn gọi PracticeService khi buổi
 * luyện kết thúc. Đổi số phút mỗi ngày dùng PUT /api/users/me (trường dailyGoalMinutes).
 *
 * Đường dẫn               Mô tả
 * GET /api/goals/today     trạng thái, tiến độ, chuỗi ngày, danh sách buổi luyện hôm nay
 */
@Tag(name = "9. Mục tiêu hôm nay",
        description = "Mục tiêu luyện nói mỗi ngày: đã luyện bao nhiêu phút, chuỗi ngày liên tiếp và chi tiết từng buổi. "
                + "Đổi số phút mỗi ngày bằng PUT /api/users/me (dailyGoalMinutes).")
@RestController
@RequestMapping("/api/goals")
public class GoalController {

    private final GoalService goalService;

    public GoalController(GoalService goalService) {
        this.goalService = goalService;
    }

    /** MỤC TIÊU HÔM NAY của người đang đăng nhập (id lấy từ token). Luồng: xem GoalService.today. */
    @Operation(summary = "Mục tiêu hôm nay (thẻ ở Trang chủ và màn Mục tiêu hôm nay)", description = """
            **Khi nào gọi:** khi mở Trang chủ, khi mở màn "Mục tiêu hôm nay", và **mỗi lần quay lại các màn đó** (ví dụ sau khi kết thúc một buổi luyện),
            vì buổi luyện **chỉ được tính khi đã kết thúc**. Cần `Authorization: Bearer`.

            **Nhận:**
            - `state`: chọn màn hình. `NOT_STARTED` = "Chưa đạt" (hôm nay chưa luyện), `IN_PROGRESS` = "Đang đạt" (đã luyện, chưa đủ),
              `ACHIEVED` = "Đã đạt".
            - `goalMinutes` và `doneSeconds`: vòng tròn "7/10 phút". Số phút đã luyện = `doneSeconds / 60` (làm tròn xuống);
              còn thiếu = `goalMinutes * 60 - doneSeconds` giây. Mục tiêu của **hôm nay** không đổi trong ngày dù người dùng đổi mục tiêu
              (mục tiêu mới áp dụng từ ngày mai).
            - `streak`: `current` (chuỗi hiện tại, đã tính hôm nay nếu hôm nay đã đạt), `best` (kỷ lục), `atRisk` (chuỗi đang có nhưng hôm nay chưa đạt:
              hiện dòng "Chuỗi N ngày sẽ mất nếu bạn không luyện trước 24:00 hôm nay").
            - `sessions`: các buổi đã luyện hôm nay, **mới nhất trước**. Buổi `AI` có `topic` (chủ đề); buổi `HUMAN` có `peer` (tên, ảnh người cùng luyện).
              Cả hai đều có `durationSeconds` và `startedAt`.

            **Quy tắc:** ngày tính theo **giờ Việt Nam** (hết ngày lúc 24:00 giờ Việt Nam). Buổi luyện dưới 30 giây không được tính. Chuỗi tăng thêm 1
            mỗi ngày đạt mục tiêu; bỏ một ngày là chuỗi về 0 (kỷ lục giữ nguyên).
            """)
    @ApiResponse(responseCode = "200", description = "Mục tiêu hôm nay.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @GetMapping("/today")
    public GoalTodayResponse today(@AuthenticationPrincipal AuthPrincipal principal) {
        return goalService.today(principal.userId());
    }
}

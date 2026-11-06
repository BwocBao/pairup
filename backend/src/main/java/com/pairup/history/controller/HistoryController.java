package com.pairup.history.controller;

import com.pairup.common.security.AuthPrincipal;
import com.pairup.history.dto.MatchHistoryPageResponse;
import com.pairup.history.service.HistoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Lịch sử luyện tập của chính người đang đăng nhập (id lấy từ token). Luồng: xem HistoryService.matches. */
@Tag(name = "9. Tiến bộ và lịch sử",
        description = "Màn Tiến bộ (chuỗi ngày, số phút theo tuần/tháng, tiến độ lên trình độ), hành trình trình độ và lịch sử các buổi luyện với người.")
@RestController
@RequestMapping("/api/history")
public class HistoryController {

    private final HistoryService history;

    public HistoryController(HistoryService history) {
        this.history = history;
    }

    @Operation(summary = "Lịch sử các buổi luyện với người (màn Lịch sử luyện tập)", description = """
            **Khi nào gọi:** mở màn Lịch sử luyện tập, và khi cuộn tới cuối danh sách để tải thêm. Cần `Authorization: Bearer`.

            **Kết quả:** `items` là các buổi ghép ngẫu nhiên **đã kết thúc**, **mới nhất ở đầu**; `hasMore` cho biết còn buổi cũ hơn không. Mỗi buổi có
            người đã luyện cùng (`peer`), chủ đề, giờ bắt đầu và kết thúc, `durationSeconds` (thời lượng nói thật), lý do kết thúc, đánh giá của chính mình
            (`myRating`) và `conversationId` cùng `friendStatus` để hiện nút **"Kết bạn"** (chưa là bạn) hoặc **"Mời luyện lại"** (đã là bạn) và mở đoạn chat.

            **Phân trang:** trang đầu không truyền `before`. Trang kế tiếp truyền `before` = `startedAt` của buổi **cuối** trang trước (đúng chuỗi giờ nhận được),
            chỉ có hasMore = true mới cần gọi tiếp. `limit` từ 1 đến 50 (mặc định 20).

            Chỉ gồm buổi ghép ngẫu nhiên với người lạ. Lịch sử luyện với AI thuộc gia sư AI; cuộc gọi với bạn bè không nằm ở đây.
            """)
    @ApiResponse(responseCode = "200", description = "Một trang lịch sử (có thể rỗng).")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `limit` không nằm trong khoảng 1 đến 50, hoặc `before` không phải giờ hợp lệ.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @GetMapping("/matches")
    public MatchHistoryPageResponse matches(@AuthenticationPrincipal AuthPrincipal principal,
                                            @Parameter(description = "Giờ bắt đầu (ISO-8601, UTC) của buổi cuối trang trước; bỏ trống để lấy trang đầu.",
                                                    example = "2026-11-06T14:00:00Z")
                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant before,
                                            @Parameter(description = "Số buổi mỗi trang (1 đến 50).", example = "20")
                                            @RequestParam(required = false) Integer limit) {
        return history.matches(principal.userId(), before, limit);
    }
}

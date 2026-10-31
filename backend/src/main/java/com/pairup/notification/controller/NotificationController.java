package com.pairup.notification.controller;

import com.pairup.common.security.AuthPrincipal;
import com.pairup.notification.dto.NotificationPage;
import com.pairup.notification.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * API màn Thông báo.
 *
 * Đường dẫn                                  Mô tả
 * GET /api/notifications                      danh sách (mới nhất trước), bộ lọc Chưa đọc, phân trang, kèm số chưa đọc
 * PUT /api/notifications/{id}/read            đánh dấu một thông báo đã đọc
 * PUT /api/notifications/read-all             đánh dấu tất cả đã đọc
 *
 * Đăng ký mã thiết bị FCM (nhận thông báo đẩy) là việc khác, xem DeviceTokenController.
 */
@Tag(name = "8. Tin nhắn")
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @Operation(summary = "Danh sách thông báo (màn Thông báo)", description = """
            **Khi nào gọi:** mở màn Thông báo, đổi bộ lọc Tất cả / Chưa đọc, cuộn xuống xem cũ hơn, và để lấy `unreadCount` cho chấm đỏ. Cần `Authorization: Bearer`.

            **Có những loại nào** (`type`): `FRIEND_REQUEST` (có người muốn kết bạn; còn nút **Chấp nhận / Từ chối** khi `resolved` = `false`, gọi API kết bạn với `conversationId`),
            `FRIEND_ACCEPTED` (hai bạn đã là bạn), `FRIEND_DECLINED` (người kia đã từ chối), `MISSED_CALL` (cuộc gọi lỡ; nút **"Mời luyện lại"** = gọi lại bằng
            `POST /api/conversations/{conversationId}/call`). App tự dựng câu chữ từ `type` và `actor`, và nhóm theo ngày (Hôm nay, Hôm qua, Cũ hơn) từ `createdAt`.

            **Phân trang:** mới nhất trước. Trang đầu bỏ trống `before`; muốn xem cũ hơn thì truyền `before` = `id` của thông báo **cuối** danh sách. `limit` từ 1 đến 100, mặc định 30.
            `hasMore` = `true` nghĩa là còn nữa. `unreadOnly=true` chỉ trả thông báo chưa đọc.

            `unreadCount` luôn là tổng số chưa đọc của cả tài khoản, không phụ thuộc trang hay bộ lọc. Thông báo mới trong lúc đang xem vẫn lấy được vì phân trang theo `id`, không theo số trang.
            """)
    @ApiResponse(responseCode = "200", description = "Một trang thông báo cùng tổng số chưa đọc.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `limit` ngoài 1 đến 100, hoặc `before` / `unreadOnly` sai kiểu.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @GetMapping
    public NotificationPage list(@AuthenticationPrincipal AuthPrincipal principal,
                                 @Parameter(description = "Chỉ lấy thông báo chưa đọc (bộ lọc Chưa đọc). Mặc định false.") @RequestParam(defaultValue = "false") boolean unreadOnly,
                                 @Parameter(description = "Chỉ lấy các thông báo CŨ HƠN thông báo có mã này (cuộn xuống). Bỏ trống để từ mới nhất.") @RequestParam(required = false) Long before,
                                 @Parameter(description = "Số thông báo tối đa mỗi trang, từ 1 đến 100. Mặc định 30.") @RequestParam(required = false) Integer limit) {
        return notificationService.list(principal.userId(), unreadOnly, before, limit);
    }

    @Operation(summary = "Đánh dấu một thông báo đã đọc", description = """
            **Khi nào gọi:** người dùng chạm vào một thông báo (hoặc bấm một nút trong thẻ). Cần `Authorization: Bearer`.

            **Kết quả:** thông báo thành đã đọc (hết nền xanh, `unreadCount` giảm 1). Đã đọc từ trước thì không làm gì và vẫn trả `204` (bấm lặp lại vô hại).
            Không đổi trạng thái xử lý của lời mời kết bạn: nút Chấp nhận / Từ chối chỉ mất khi lời mời được trả lời.
            """)
    @ApiResponse(responseCode = "204", description = "Đã đánh dấu đã đọc.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có thông báo này, hoặc nó là của người khác.")
    @PutMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markRead(@AuthenticationPrincipal AuthPrincipal principal,
                         @Parameter(description = "Mã thông báo (`id` trong danh sách).", example = "58") @PathVariable Long id) {
        notificationService.markRead(principal.userId(), id);
    }

    @Operation(summary = "Đánh dấu tất cả thông báo đã đọc", description = """
            **Khi nào gọi:** người dùng chọn "Đánh dấu tất cả đã đọc" trong sheet tùy chọn của màn Thông báo. Cần `Authorization: Bearer`.

            **Kết quả:** mọi thông báo chưa đọc của bạn thành đã đọc (`unreadCount` về 0). Không có gì chưa đọc thì không làm gì và vẫn trả `204`.
            Không đổi trạng thái xử lý của lời mời kết bạn đang chờ.
            """)
    @ApiResponse(responseCode = "204", description = "Đã đánh dấu tất cả đã đọc.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @PutMapping("/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markAllRead(@AuthenticationPrincipal AuthPrincipal principal) {
        notificationService.markAllRead(principal.userId());
    }
}

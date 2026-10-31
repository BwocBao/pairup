package com.pairup.push.controller;

import com.pairup.common.security.AuthPrincipal;
import com.pairup.push.dto.RegisterTokenRequest;
import com.pairup.push.service.PushService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Đăng ký mã thiết bị FCM để nhận thông báo đẩy (hiện dùng cho cuộc gọi đến khi app tắt hoặc ở nền).
 *
 * Đường dẫn                                       Mô tả
 * POST /api/notifications/register-token          đăng ký mã FCM của máy này cho người đang đăng nhập
 * POST /api/notifications/unregister-token        xóa mã của máy này (đăng xuất)
 */
@Tag(name = "6. Mật khẩu và thiết bị")
@RestController
@RequestMapping("/api/notifications")
public class DeviceTokenController {

    private final PushService pushService;

    public DeviceTokenController(PushService pushService) {
        this.pushService = pushService;
    }

    @Operation(summary = "Đăng ký mã thiết bị để nhận thông báo đẩy (FCM)", description = """
            **Khi nào gọi:** sau khi đăng nhập thành công, mỗi lần mở app, và mỗi khi Firebase đổi mã (`FirebaseMessagingService.onNewToken`).
            Cần `Authorization: Bearer`. Không đăng ký thì khi app tắt hoặc ở nền sẽ **không** nhận được cuộc gọi đến (WebSocket chỉ chạy khi app đang mở).

            **Kết quả:** server ghi mã của máy này cho người đang đăng nhập. Gọi lặp lại vô hại. Nếu máy này từng đăng nhập tài khoản khác thì mã
            chuyển sang tài khoản hiện tại (người trước không nhận thông báo trên máy này nữa). Mỗi người giữ tối đa 10 máy mới nhất.

            **Nhận:** không có nội dung. Thông báo đẩy là **tin dữ liệu** (không có phần hiển thị sẵn), app tự dựng giao diện từ trường `type`
            (xem `docs/android-guide.md` mục cuộc gọi).
            """)
    @ApiResponse(responseCode = "204", description = "Đã ghi mã thiết bị.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: mã trống hoặc dài quá 255 ký tự.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @PostMapping("/register-token")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void register(@AuthenticationPrincipal AuthPrincipal principal, @Valid @RequestBody RegisterTokenRequest request) {
        pushService.register(principal.userId(), request.fcmToken());
    }

    @Operation(summary = "Xóa mã thiết bị của máy này (khi đăng xuất)", description = """
            **Khi nào gọi:** ngay **trước** khi gọi đăng xuất, để người vừa đăng xuất không còn nhận cuộc gọi trên máy này. Cần `Authorization: Bearer`.

            **Kết quả:** xóa mã nếu nó đang thuộc về người đang đăng nhập; mã không có hoặc thuộc người khác thì không làm gì (vẫn trả `204`,
            không ai xóa được mã của người khác).

            **Nhận:** không có nội dung.
            """)
    @ApiResponse(responseCode = "204", description = "Đã xử lý (mã không còn gắn với tài khoản này).")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: mã trống hoặc dài quá 255 ký tự.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @PostMapping("/unregister-token")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unregister(@AuthenticationPrincipal AuthPrincipal principal, @Valid @RequestBody RegisterTokenRequest request) {
        pushService.unregister(principal.userId(), request.fcmToken());
    }
}

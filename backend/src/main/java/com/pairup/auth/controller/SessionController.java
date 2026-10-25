package com.pairup.auth.controller;

import com.pairup.auth.dto.SessionResponse;
import com.pairup.auth.service.SessionService;
import com.pairup.common.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** API về các thiết bị đang đăng nhập của chính người dùng. Cần đăng nhập. */
@Tag(name = "6. Mật khẩu và thiết bị",
        description = "Đổi mật khẩu khi đang đăng nhập, xem và đăng xuất từng thiết bị đang đăng nhập.")
@RestController
@RequestMapping("/api/users/me/sessions")
public class SessionController {

    private final SessionService sessionService;

    public SessionController(SessionService sessionService) {
        this.sessionService = sessionService;
    }

    /**
     * DANH SÁCH THIẾT BỊ ĐANG ĐĂNG NHẬP (màn "Thiết bị đăng nhập"). Luồng:
     * 1. Lấy userId và họ (familyId) của thiết bị đang gọi từ token.
     * 2. SessionService gom các họ còn token dùng được của người này (mỗi họ là một thiết bị).
     * 3. Thiết bị nào trùng họ với token đang gọi được đánh dấu current = true ("Thiết bị này").
     */
    @Operation(summary = "Danh sách thiết bị đang đăng nhập", description = """
            **Khi nào gọi:** màn Thiết bị đăng nhập. Cần `Authorization: Bearer`.

            **Nhận:** mảng các thiết bị, mỗi thiết bị gồm `familyId` (định danh thiết bị), `deviceName` (tên máy app gửi lúc đăng nhập, có thể rỗng),
            `lastActiveAt` (lần cuối làm mới token, xấp xỉ hoạt động lần cuối, chính xác cỡ 15 phút), `current` (`true` nếu là máy đang gọi,
            hiện nhãn Thiết bị này).

            **Lưu ý:** mỗi thiết bị chỉ hiện một dòng dù đã làm mới token nhiều lần.
            """)
    @ApiResponse(responseCode = "200", description = "Danh sách thiết bị đang đăng nhập của người dùng.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @GetMapping
    public List<SessionResponse> sessions(@AuthenticationPrincipal AuthPrincipal principal) {
        return sessionService.list(principal.userId(), principal.familyId());
    }

    /**
     * ĐĂNG XUẤT MỘT THIẾT BỊ (nút "Đăng xuất" cạnh mỗi thiết bị). Luồng:
     * 1. familyId lấy từ đường dẫn (do client gửi, KHÔNG tin được).
     * 2. SessionService kiểm tra họ này thuộc về chính người đang gọi, không thuộc thì 404.
     * 3. Thu hồi họ: refresh token hết dùng được, access token của thiết bị đó bị chặn NGAY (Redis).
     *    Xóa chính thiết bị đang dùng cũng được, tương đương đăng xuất.
     * 4. Trả 204 (không nội dung). familyId không đúng dạng UUID thì 400.
     */
    @Operation(summary = "Đăng xuất một thiết bị", description = """
            **Khi nào gọi:** nút Đăng xuất cạnh một thiết bị trong màn Thiết bị đăng nhập. Cần `Authorization: Bearer`.

            **Gửi:** `familyId` của thiết bị cần đăng xuất, lấy từ danh sách thiết bị (đặt trên đường dẫn).

            **Kết quả:** `204`. Token của thiết bị đó vô hiệu ngay. Xóa chính thiết bị đang dùng (`current = true`) thì tương đương Đăng xuất:
            app nên xóa token và về màn Đăng nhập.

            **Bảo mật:** chỉ xóa được thiết bị của chính mình. `familyId` của người khác hoặc không tồn tại đều trả `404`.
            """)
    @ApiResponse(responseCode = "204", description = "Đã đăng xuất thiết bị.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: `familyId` không đúng dạng UUID.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @ApiResponse(responseCode = "404", description = "`NOT_FOUND`: không có thiết bị này (hoặc không thuộc về bạn).")
    @DeleteMapping("/{familyId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeSession(@AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID familyId) {
        sessionService.revoke(principal.userId(), familyId);
    }
}

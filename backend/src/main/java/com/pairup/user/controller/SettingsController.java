package com.pairup.user.controller;

import com.pairup.common.security.AuthPrincipal;
import com.pairup.user.dto.SettingsResponse;
import com.pairup.user.dto.UpdateSettingsRequest;
import com.pairup.user.service.SettingsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** API cài đặt của chính người dùng (nhắc luyện tập, giọng gia sư AI, quyền riêng tư, thông báo). Cần đăng nhập. */
@Tag(name = "7. Cài đặt",
        description = "Cài đặt cá nhân lưu trên máy chủ để đồng bộ giữa các thiết bị: nhắc luyện tập, giọng gia sư AI, quyền riêng tư, thông báo.")
@RestController
@RequestMapping("/api/users/me/settings")
public class SettingsController {

    private final SettingsService settingsService;

    public SettingsController(SettingsService settingsService) {
        this.settingsService = settingsService;
    }

    /**
     * LẤY CÀI ĐẶT. Luồng: lấy cài đặt của người dùng theo id từ token; nếu chưa có thì tạo bộ mặc định
     * rồi trả luôn, nên app không bao giờ gặp "chưa có cài đặt".
     */
    @Operation(summary = "Xem cài đặt", description = """
            **Khi nào gọi:** khi mở các màn Cài đặt (Nhắc luyện tập, Giọng gia sư AI, Quyền riêng tư) hoặc đăng nhập trên máy mới
            để đồng bộ. Cần `Authorization: Bearer`.

            **Nhận:** toàn bộ cài đặt. Lần đầu server tự tạo bộ mặc định (nhắc luyện tập tắt, nhắc mọi ngày, tốc độ gia sư 1.00,
            hiện trạng thái online, cho AI nhớ buổi trước) nên app không bao giờ gặp tình huống chưa có cài đặt.

            **Các trường:**

            | Trường | Ý nghĩa |
            |---|---|
            | `reminderEnabled` | bật nhắc luyện tập |
            | `reminderTime` | giờ nhắc dạng `HH:mm:ss`, `null` nếu chưa đặt |
            | `reminderDays` | ngày nhắc, số từ 0 đến 127, mỗi bit một ngày: bit0 = Thứ 2, bit1 = Thứ 3, ..., bit6 = Chủ nhật. `127` = mọi ngày, `31` = Thứ 2 đến Thứ 6, `96` = cuối tuần |
            | `aiSpeed` | tốc độ giọng gia sư AI: `0.75`, `1.00` hoặc `1.25` |
            | `aiShowSubtitle`, `aiShowTranslation` | hiện phụ đề, hiện bản dịch trong buổi luyện với AI |
            | `showOnline` | cho người khác thấy mình đang online |
            | `allowInvites` | cho phép nhận lời mời luyện |
            | `aiMemoryEnabled` | cho AI nhớ nội dung các buổi trước |
            | `pushEnabled` | bật thông báo đẩy khi không mở app: tin nhắn mới và kết bạn. Tắt thì server không đẩy hai loại này nữa; **cuộc gọi đến vẫn đổ chuông** (tắt cũng lỡ cuộc gọi thì vô nghĩa) |
            """)
    @ApiResponse(responseCode = "200", description = "Cài đặt đầy đủ của người dùng.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @GetMapping
    public SettingsResponse settings(@AuthenticationPrincipal AuthPrincipal principal) {
        return SettingsResponse.from(settingsService.get(principal.userId()));
    }

    /**
     * SỬA CÀI ĐẶT (từng phần). Luồng: client chỉ gửi những trường muốn đổi; SettingsService kiểm tra (tốc độ AI
     * chỉ 0.75/1.00/1.25, ngày nhắc 0..127) rồi ghi đè; trả cài đặt đầy đủ sau khi sửa.
     * Lỗi: 400 (giá trị sai), 401.
     */
    @Operation(summary = "Sửa cài đặt (sửa từng phần)", description = """
            **Khi nào gọi:** mỗi khi người dùng đổi một công tắc hoặc giá trị ở các màn Cài đặt. Cần `Authorization: Bearer`.

            **Gửi:** chỉ những trường vừa đổi, trường nào không gửi thì giữ nguyên. Ví dụ bật nhắc luyện tập lúc 8 giờ tối từ Thứ 2 đến Thứ 6:
            `{"reminderEnabled": true, "reminderTime": "20:00", "reminderDays": 31}`.

            **Giá trị hợp lệ:** `aiSpeed` chỉ nhận `0.75`, `1.00`, `1.25`; `reminderDays` từ 0 đến 127 (xem cách tính ở API xem cài đặt);
            `reminderTime` dạng `HH:mm` (ví dụ `20:00`).

            **Nhận:** cài đặt đầy đủ sau khi sửa, app cập nhật giao diện theo kết quả này.
            """)
    @ApiResponse(responseCode = "200", description = "Cài đặt đầy đủ sau khi sửa.")
    @ApiResponse(responseCode = "400", description = "`VALIDATION_ERROR`: giá trị ngoài phạm vi hoặc giờ sai định dạng.")
    @ApiResponse(responseCode = "401", description = "Chưa đăng nhập hoặc token hết hạn.")
    @PutMapping
    public SettingsResponse updateSettings(@AuthenticationPrincipal AuthPrincipal principal,
                                           @Valid @RequestBody UpdateSettingsRequest request) {
        return SettingsResponse.from(settingsService.update(principal.userId(), request));
    }
}

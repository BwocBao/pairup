package com.pairup.user.dto;

import com.pairup.user.entity.UserPreference;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalTime;

/**
 * Cài đặt trả về cho app (các màn Nhắc luyện tập, Giọng gia sư AI, Quyền riêng tư).
 * reminderTime được trả dạng "HH:mm:ss" (ví dụ "20:00:00"), có thể null nếu chưa đặt.
 * reminderDays là mặt nạ bit 7 ngày (bit0 = T2 ... bit6 = CN).
 */
public record SettingsResponse(
        @Schema(description = "Đang bật nhắc luyện tập.")
        boolean reminderEnabled,
        @Schema(type = "string", description = "Giờ nhắc dạng HH:mm:ss. null nếu chưa đặt.", example = "20:00:00", nullable = true)
        LocalTime reminderTime,
        @Schema(description = "Ngày nhắc, số từ 0 đến 127, mỗi bit một ngày (bit0 = Thứ 2 ... bit6 = Chủ nhật). 127 = mọi ngày, 31 = Thứ 2 đến Thứ 6, 96 = cuối tuần.", example = "127")
        int reminderDays,
        @Schema(description = "Tốc độ giọng gia sư AI: 0.75, 1.00 hoặc 1.25.", example = "1.00")
        BigDecimal aiSpeed,
        @Schema(description = "Hiện phụ đề trong buổi luyện với AI.")
        boolean aiShowSubtitle,
        @Schema(description = "Hiện bản dịch trong buổi luyện với AI.")
        boolean aiShowTranslation,
        @Schema(description = "Cho người khác thấy mình đang online.")
        boolean showOnline,
        @Schema(description = "Cho phép nhận lời mời luyện.")
        boolean allowInvites,
        @Schema(description = "Cho AI nhớ nội dung các buổi luyện trước.")
        boolean aiMemoryEnabled,
        @Schema(description = "Bật thông báo đẩy.")
        boolean pushEnabled) {

    public static SettingsResponse from(UserPreference p) {
        return new SettingsResponse(
                p.isReminderEnabled(), p.getReminderTime(), p.getReminderDays(),
                p.getAiSpeed(), p.isAiShowSubtitle(), p.isAiShowTranslation(),
                p.isShowOnline(), p.isAllowInvites(), p.isAiMemoryEnabled(), p.isPushEnabled());
    }
}

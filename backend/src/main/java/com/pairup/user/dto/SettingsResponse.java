package com.pairup.user.dto;

import com.pairup.user.entity.UserPreference;
import java.math.BigDecimal;
import java.time.LocalTime;

/**
 * Cài đặt trả về cho app (các màn Nhắc luyện tập, Giọng gia sư AI, Quyền riêng tư).
 * reminderTime được trả dạng "HH:mm:ss" (ví dụ "20:00:00"), có thể null nếu chưa đặt.
 * reminderDays là mặt nạ bit 7 ngày (bit0 = T2 ... bit6 = CN).
 */
public record SettingsResponse(
        boolean reminderEnabled, LocalTime reminderTime, int reminderDays,
        BigDecimal aiSpeed, boolean aiShowSubtitle, boolean aiShowTranslation,
        boolean showOnline, boolean allowInvites, boolean aiMemoryEnabled, boolean pushEnabled) {

    public static SettingsResponse from(UserPreference p) {
        return new SettingsResponse(
                p.isReminderEnabled(), p.getReminderTime(), p.getReminderDays(),
                p.getAiSpeed(), p.isAiShowSubtitle(), p.isAiShowTranslation(),
                p.isShowOnline(), p.isAllowInvites(), p.isAiMemoryEnabled(), p.isPushEnabled());
    }
}

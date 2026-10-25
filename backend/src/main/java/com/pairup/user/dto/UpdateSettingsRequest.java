package com.pairup.user.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.math.BigDecimal;
import java.time.LocalTime;

/**
 * Dữ liệu client gửi khi SỬA CÀI ĐẶT. Gửi trường nào thì sửa trường đó, trường nào null (không gửi) thì GIỮ NGUYÊN.
 * Vì vậy dùng Boolean/Integer/BigDecimal (kiểu bọc, cho phép null) thay vì boolean/int.
 * Giá trị của aiSpeed (0.75, 1.00, 1.25) được SettingsService kiểm tra.
 */
public record UpdateSettingsRequest(
        Boolean reminderEnabled,
        LocalTime reminderTime,
        @Min(0) @Max(127) Integer reminderDays,
        BigDecimal aiSpeed,
        Boolean aiShowSubtitle,
        Boolean aiShowTranslation,
        Boolean showOnline,
        Boolean allowInvites,
        Boolean aiMemoryEnabled,
        Boolean pushEnabled) {
}

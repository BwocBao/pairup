package com.pairup.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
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
        @Schema(description = "Bật hoặc tắt nhắc luyện tập. Không gửi thì giữ nguyên.", example = "true")
        Boolean reminderEnabled,
        @Schema(type = "string", description = "Giờ nhắc dạng HH:mm.", example = "20:00")
        LocalTime reminderTime,
        @Schema(description = "Ngày nhắc, số từ 0 đến 127, mỗi bit một ngày (bit0 = Thứ 2 ... bit6 = Chủ nhật). 127 = mọi ngày, 31 = Thứ 2 đến Thứ 6, 96 = cuối tuần.", example = "31")
        @Min(0) @Max(127) Integer reminderDays,
        @Schema(description = "Tốc độ giọng gia sư AI, chỉ nhận 0.75, 1.00 hoặc 1.25.", example = "1.00", allowableValues = {"0.75", "1.00", "1.25"})
        BigDecimal aiSpeed,
        @Schema(description = "Hiện phụ đề trong buổi luyện với AI.")
        Boolean aiShowSubtitle,
        @Schema(description = "Hiện bản dịch trong buổi luyện với AI.")
        Boolean aiShowTranslation,
        @Schema(description = "Cho người khác thấy mình đang online.")
        Boolean showOnline,
        @Schema(description = "Cho phép nhận lời mời luyện.")
        Boolean allowInvites,
        @Schema(description = "Cho AI nhớ nội dung các buổi luyện trước.")
        Boolean aiMemoryEnabled,
        @Schema(description = "Bật thông báo đẩy.")
        Boolean pushEnabled) {
}

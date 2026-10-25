package com.pairup.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Dữ liệu client gửi khi SỬA HỒ SƠ. Trường nào để null (không gửi) thì GIỮ NGUYÊN (sửa từng phần).
 *
 * CỐ Ý KHÔNG CÓ trường trình độ: trình độ chỉ do người dùng chọn lúc đăng ký rồi hệ thống tự nâng, không cho
 * sửa tay. Nếu client vẫn gửi "level" thì Spring bỏ qua trường lạ này, trình độ không đổi.
 * Vì thế các trường kiểu Integer/List (không phải int) để phân biệt "không gửi" (null) với "gửi giá trị".
 */
public record UpdateProfileRequest(
        @Schema(description = "Tên hiển thị mới, 1 đến 50 ký tự. Không gửi thì giữ nguyên.", example = "Nguyễn An")
        @Size(min = 1, max = 50) String displayName,
        @Schema(description = "Mục tiêu học mới: DAILY, TRAVEL, WORK, EXAM, FUN. Gửi mảng rỗng để xóa hết. Không gửi thì giữ nguyên.", example = "[\"WORK\", \"FUN\"]")
        List<String> goals,
        @Schema(description = "Số phút luyện mỗi ngày: 5, 10, 15 hoặc 30. Không gửi thì giữ nguyên.", example = "30", allowableValues = {"5", "10", "15", "30"})
        Integer dailyGoalMinutes) {
}

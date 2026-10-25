package com.pairup.user.dto;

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
        @Size(min = 1, max = 50) String displayName,
        List<String> goals,
        Integer dailyGoalMinutes) {
}

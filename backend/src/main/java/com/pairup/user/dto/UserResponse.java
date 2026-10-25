package com.pairup.user.dto;

import com.pairup.user.entity.User;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * Thông tin người dùng TRẢ RA NGOÀI cho client. Không có passwordHash, status, role...
 *
 * Vì sao không trả thẳng entity User: entity chứa passwordHash và mọi trường nội bộ, trả thẳng là lộ.
 * Luôn đi qua một DTO riêng, chỉ liệt kê những gì client được phép thấy. Thêm trường vào entity không
 * tự động lộ ra ngoài (an toàn theo mặc định).
 *
 * avatarUrl là null khi người dùng chưa có ảnh đại diện (app hiện ảnh mặc định).
 */
public record UserResponse(
        @Schema(description = "Mã người dùng.", example = "42")
        Long id,
        @Schema(description = "Email (chữ thường).", example = "an.nguyen@gmail.com")
        String email,
        @Schema(description = "Tên hiển thị.", example = "Nguyễn An")
        String displayName,
        @Schema(description = "Trình độ hiện tại (A1 đến C2). Hệ thống tự nâng, app chỉ hiển thị.", example = "B1")
        String level,
        @Schema(description = "Mục tiêu học: DAILY, TRAVEL, WORK, EXAM, FUN.", example = "[\"TRAVEL\"]")
        List<String> goals,
        @Schema(description = "Số phút luyện mỗi ngày: 5, 10, 15 hoặc 30.", example = "10")
        int dailyGoalMinutes,
        @Schema(description = "Đường dẫn https tới ảnh đại diện. null nếu chưa có (app hiện ảnh mặc định).", example = "https://res.cloudinary.com/demo/image/upload/v1712345678/pairup-dev/avatars/42.jpg", nullable = true)
        String avatarUrl) {

    /**
     * Đổi một User (entity) thành UserResponse (DTO trả về cho Frontend).
     *
     * TẠI SAO LẠI PHẢI DÙNG `List.copyOf(u.getGoals())` MÀ KHÔNG TRUYỀN THẲNG?
     * - Vấn đề tham chiếu: Nếu truyền thẳng `u.getGoals()`, DTO và Entity sẽ cầm chung 1 vùng nhớ.
     *   Nếu một Dev tay mơ nào đó lấy DTO này ra và lỡ gọi lệnh `add()` hoặc `remove()`,
     *   danh sách gốc trong Entity sẽ bị biến đổi theo.
     * - Thảm họa Hibernate: Khi Entity bị biến đổi, cơ chế "Dirty Checking" của Spring Boot/Hibernate
     *   sẽ phát hiện ra và ÂM THẦM kích hoạt lệnh UPDATE lưu thẳng xuống Database, làm sai lệch dữ liệu gốc.
     *
     * => GIẢI PHÁP: Dùng `List.copyOf` (từ Java 10) để làm 2 việc:
     * 1. Cắt đuôi (Copy): Bốc dữ liệu sang một danh sách mới tinh, độc lập hoàn toàn với Entity.
     * 2. Đóng băng (Immutable): Khóa cứng danh sách mới này lại. Bất cứ ai cố tình gọi lệnh sửa đổi
     *    lên danh sách này sẽ bị Java tát ngay một lỗi `UnsupportedOperationException` để cảnh cáo.
     */
    public static UserResponse from(User u) {
        return new UserResponse(u.getId(), u.getEmail(), u.getDisplayName(), u.getLevel(),
                List.copyOf(u.getGoals()), u.getDailyGoalMinutes(), u.getAvatarUrl());
    }
}

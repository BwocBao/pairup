package com.pairup.user.dto;

import com.pairup.user.entity.User;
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
public record UserResponse(Long id, String email, String displayName, String level,
                           List<String> goals, int dailyGoalMinutes, String avatarUrl) {

    /** Đổi một User (entity) thành UserResponse. List.copyOf tạo bản sao bất biến để không ai sửa nhầm entity. */
    public static UserResponse from(User u) {
        return new UserResponse(u.getId(), u.getEmail(), u.getDisplayName(), u.getLevel(),
                List.copyOf(u.getGoals()), u.getDailyGoalMinutes(), u.getAvatarUrl());
    }
}

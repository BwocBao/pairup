package com.pairup.user.service;

import com.pairup.common.error.ApiException;
import com.pairup.progress.service.GoalService;
import com.pairup.user.dto.UpdateProfileRequest;
import com.pairup.user.entity.User;
import com.pairup.user.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Nghiệp vụ liên quan tới người dùng đã đăng nhập. */
@Service
public class ProfileService {

    private final UserRepository users;
    private final GoalService goalService;

    public ProfileService(UserRepository users, GoalService goalService) {
        this.users = users;
        this.goalService = goalService;
    }

    /**
     * Lấy người dùng theo id (id lấy từ access token, không phải từ dữ liệu client gửi lên).
     * Token còn hợp lệ nhưng tài khoản đã bị xóa khỏi CSDL thì coi như chưa đăng nhập (401).
     */
    public User getById(Long id) {
        return users.findById(id).orElseThrow(() ->
                new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Tài khoản không tồn tại"));
    }

    /**
     * Ghi (hoặc xóa, khi url = null) đường dẫn ảnh đại diện. Giao dịch ngắn, chỉ một lần ghi: AvatarService gọi
     * hàm này SAU KHI đã làm xong việc gọi mạng tới Cloudinary.
     */
    @Transactional
    public User setAvatarUrl(Long userId, String url) {
        User user = getById(userId);
        user.setAvatarUrl(url);
        return user;
    }

    /**
     * SỬA HỒ SƠ (từng phần). Các bước:
     * 1. Lấy người dùng theo id từ token.
     * 2. Tên: nếu gửi thì bỏ khoảng trắng hai đầu và không được rỗng.
     * 3. Mục tiêu và số phút: kiểm tra bằng ProfileRules (cùng quy tắc với đăng ký).
     * 4. Trình độ KHÔNG ở đây: không có cách nào sửa trình độ bằng API này.
     *    Đổi số phút mỗi ngày: khóa mục tiêu CŨ của hôm nay trước (GoalService.lockTodayGoal), nên mục tiêu mới chỉ áp dụng từ ngày mai.
     * 5. Không cần gọi save: User đang được Hibernate theo dõi trong giao dịch (@Transactional), sửa xong
     *    tự ghi xuống CSDL khi giao dịch kết thúc.
     * Kiểm tra hết mọi trường TRƯỚC khi sửa, để lỗi ở trường sau không làm trường trước bị sửa dở: ném lỗi thì
     * giao dịch hủy, nhưng thứ tự này còn giúp đọc code dễ hơn.
     */
    @Transactional
    public User updateProfile(Long userId, UpdateProfileRequest req) {
        User user = getById(userId);

        String name = null;
        if (req.displayName() != null) {
            name = req.displayName().trim();
            if (name.isEmpty()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Tên hiển thị không được để trống");
            }
        }
        var goals = req.goals() == null ? null : ProfileRules.validGoals(req.goals());
        Integer minutes = req.dailyGoalMinutes() == null ? null : ProfileRules.validMinutes(req.dailyGoalMinutes());

        if (name != null) user.setDisplayName(name);
        if (goals != null) {
            user.getGoals().clear();
            user.getGoals().addAll(goals);
        }
        if (minutes != null) {
            if (minutes != user.getDailyGoalMinutes()) {
                goalService.lockTodayGoal(userId, user.getDailyGoalMinutes());   // mục tiêu mới chỉ áp dụng từ ngày mai
            }
            user.setDailyGoalMinutes(minutes);
        }
        return user;
    }
}

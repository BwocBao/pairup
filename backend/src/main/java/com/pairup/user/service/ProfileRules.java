package com.pairup.user.service;

import com.pairup.common.error.ApiException;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;

/**
 * Quy tắc hợp lệ của hồ sơ, dùng chung cho ĐĂNG KÝ (AuthService, module auth) và SỬA HỒ SƠ (ProfileService,
 * module user). Gom về một chỗ để hai nơi không bao giờ lệch nhau (sửa quy tắc một lần là đủ).
 * Đặt trong user/service vì đây là quy tắc về dữ liệu người dùng; module auth gọi sang khi đăng ký.
 */
public final class ProfileRules {

    public static final Set<String> GOALS = Set.of("DAILY", "TRAVEL", "WORK", "EXAM", "FUN");
    public static final Set<Integer> MINUTES = Set.of(5, 10, 15, 30);
    public static final int DEFAULT_MINUTES = 10;

    private ProfileRules() {
    }

    /** Danh sách mục tiêu: null coi như rỗng; có giá trị lạ thì báo 400. Trả về danh sách đã kiểm tra. */
    public static List<String> validGoals(List<String> goals) {
        List<String> result = goals == null ? List.of() : goals;
        if (!GOALS.containsAll(result)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Mục tiêu không hợp lệ, chỉ nhận: " + GOALS);
        }
        return result;
    }

    /** Số phút mỗi ngày: null dùng mặc định (10); chỉ nhận 5, 10, 15, 30. */
    public static int validMinutes(Integer minutes) {
        int value = minutes == null ? DEFAULT_MINUTES : minutes;
        if (!MINUTES.contains(value)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Số phút mỗi ngày chỉ nhận 5, 10, 15 hoặc 30");
        }
        return value;
    }
}

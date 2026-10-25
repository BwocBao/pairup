package com.pairup.user.service;

import com.pairup.common.error.ApiException;
import com.pairup.user.dto.UpdateSettingsRequest;
import com.pairup.user.entity.UserPreference;
import com.pairup.user.repository.UserPreferenceRepository;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Đọc và sửa cài đặt của người dùng (bảng user_preference). */
@Service
public class SettingsService {

    /** Ba tốc độ gia sư được phép (khớp ràng buộc CHECK trong V3). So sánh bằng compareTo vì 1.0 và 1.00 là một. */
    private static final List<BigDecimal> AI_SPEEDS =
            List.of(new BigDecimal("0.75"), new BigDecimal("1.00"), new BigDecimal("1.25"));

    private final UserPreferenceRepository prefs;

    public SettingsService(UserPreferenceRepository prefs) {
        this.prefs = prefs;
    }

    /**
     * LẤY CÀI ĐẶT. Người chưa từng mở cài đặt chưa có dòng nào: ta TẠO dòng mặc định ngay lúc đó
     * ("lấy hoặc tạo"). Nhờ vậy API luôn trả được một bộ cài đặt đầy đủ, app không phải xử lý trường hợp "chưa có".
     */
    @Transactional
    public UserPreference get(Long userId) {
        return prefs.findById(userId).orElseGet(() -> prefs.save(new UserPreference(userId)));
    }

    /**
     * SỬA CÀI ĐẶT (từng phần). Các bước:
     * 1. Lấy (hoặc tạo) cài đặt hiện tại.
     * 2. Với mỗi trường client gửi (khác null), kiểm tra rồi ghi đè; trường null thì giữ nguyên.
     * 3. Không cần gọi save: đối tượng đang được Hibernate theo dõi trong giao dịch, sửa xong tự ghi xuống CSDL.
     */
    @Transactional
    public UserPreference update(Long userId, UpdateSettingsRequest req) {
        UserPreference p = get(userId);

        if (req.reminderEnabled() != null) p.setReminderEnabled(req.reminderEnabled());
        if (req.reminderTime() != null) p.setReminderTime(req.reminderTime());
        if (req.reminderDays() != null) p.setReminderDays(req.reminderDays());   // 0..127 đã kiểm tra ở DTO
        if (req.aiSpeed() != null) {
            boolean allowed = AI_SPEEDS.stream().anyMatch(s -> s.compareTo(req.aiSpeed()) == 0);
            if (!allowed) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                        "Tốc độ gia sư chỉ nhận 0.75, 1.00 hoặc 1.25");
            }
            p.setAiSpeed(req.aiSpeed().setScale(2));                              // lưu dạng 1.00, không phải 1.0
        }
        if (req.aiShowSubtitle() != null) p.setAiShowSubtitle(req.aiShowSubtitle());
        if (req.aiShowTranslation() != null) p.setAiShowTranslation(req.aiShowTranslation());
        if (req.showOnline() != null) p.setShowOnline(req.showOnline());
        if (req.allowInvites() != null) p.setAllowInvites(req.allowInvites());
        if (req.aiMemoryEnabled() != null) p.setAiMemoryEnabled(req.aiMemoryEnabled());
        if (req.pushEnabled() != null) p.setPushEnabled(req.pushEnabled());
        return p;
    }
}

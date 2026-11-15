package com.pairup.user.service;

import com.pairup.common.error.ApiException;
import com.pairup.presence.PresenceVisibilityChanged;
import com.pairup.user.dto.UpdateSettingsRequest;
import com.pairup.user.entity.UserPreference;
import com.pairup.user.repository.UserPreferenceRepository;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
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

    private final ApplicationEventPublisher events;

    public SettingsService(UserPreferenceRepository prefs, ApplicationEventPublisher events) {
        this.prefs = prefs;
        this.events = events;
    }

    /**
     * LẤY HOẶC TẠO CÀI ĐẶT NGƯỜI DÙNG (Lazy Initialization an toàn)
     *
     * TẠI SAO KHÔNG DÙNG `.orElseGet(() -> prefs.save(...))` NHƯ BÌNH THƯỜNG?
     * - Lỗ hổng Race Condition: Nếu app gọi API 2 lần cùng một lúc (do lag mạng hoặc click đúp).
     *   Cả 2 request cùng thấy DB trống -> Cùng gọi lệnh `save()`.
     * - Hậu quả: Request đến sau bị Database tát thẳng tay vì vi phạm trùng ID (Khóa chính),
     *   văng lỗi Exception không ai đỡ -> API sập luồng, trả về HTTP 500 nát bét.
     *
     * CÁCH GIẢI QUYẾT: ĐÁ QUẢ BÓNG PHÂN XỬ XUỐNG CẤP DATABASE
     * 1. `insertIfAbsent`: Chạy lệnh `INSERT ... ON CONFLICT DO NOTHING`. Ta dặn Database:
     *    "Nếu chưa có thì mài tạo, nếu có thằng khác nhanh tay tạo trước rồi thì im lặng bỏ qua nhé".
     *    Nhờ vậy, dù hàng chục request lao vào cùng lúc, KHÔNG CÓ LỖI NÀO BỊ VĂNG RA.
     * 2. `findById` (lần 2): Sau khi chèn an toàn, ta đọc lại. Dù dòng cài đặt đó do chính ta
     *    vừa tạo, hay do thằng khác vừa tạo hộ, ta đều chắc chắn 100% lấy được dữ liệu.
     */
    @Transactional
    public UserPreference get(Long userId) {
        return prefs.findById(userId).orElseGet(() -> {
            prefs.insertIfAbsent(userId);
            return prefs.findById(userId).orElseThrow();
        });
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
        if (req.showOnline() != null && req.showOnline() != p.isShowOnline()) {
            p.setShowOnline(req.showOnline());
            events.publishEvent(new PresenceVisibilityChanged(userId, req.showOnline()));   // bạn bè được báo online/offline ngay (PresencePublisher)
        }
        if (req.allowInvites() != null) p.setAllowInvites(req.allowInvites());
        if (req.aiMemoryEnabled() != null) p.setAiMemoryEnabled(req.aiMemoryEnabled());
        if (req.pushEnabled() != null) p.setPushEnabled(req.pushEnabled());
        return p;
    }
}

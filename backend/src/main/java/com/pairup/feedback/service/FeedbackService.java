package com.pairup.feedback.service;

import com.pairup.common.error.ApiException;
import com.pairup.common.ratelimit.RateLimiter;
import com.pairup.feedback.dto.FeedbackRequest;
import com.pairup.feedback.dto.FeedbackResponse;
import com.pairup.feedback.entity.AppFeedback;
import com.pairup.feedback.repository.AppFeedbackRepository;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Góp ý và báo lỗi từ màn "Gửi góp ý". Chỉ lưu lại để nhóm phát triển đọc (web admin làm sau); không gửi thông báo cho ai.
 *
 * Giới hạn số lần gửi mỗi người mỗi giờ để màn này không bị dùng làm công cụ spam. Ảnh chụp màn hình CHƯA có (cột screenshot_url để dành,
 * cần API tải ảnh lên kho ảnh).
 */
@Service
public class FeedbackService {

    private static final Set<String> TYPES = Set.of(AppFeedback.SUGGESTION, AppFeedback.BUG);
    private static final Set<String> AREAS = Set.of("LOGIN", "MATCHING", "AI_TUTOR", "CALL", "NOTIFICATION");
    private static final int MAX_CONTENT = 2000;

    private final AppFeedbackRepository feedback;
    private final RateLimiter rateLimiter;

    @Value("${pairup.rate-limit.feedback-per-hour:5}") private int perHour;

    public FeedbackService(AppFeedbackRepository feedback, RateLimiter rateLimiter) {
        this.feedback = feedback;
        this.rateLimiter = rateLimiter;
    }

    /**
     * Các bước:
     * 1. Kiểm tra hình thức: loại thuộc SUGGESTION hoặc BUG; khu vực (nếu có) thuộc danh sách, không trùng, tối đa 5; số sao 1 đến 5; nội dung 1 đến 2000 ký tự
     *    sau khi cắt khoảng trắng hai đầu.
     * 2. Giới hạn tần suất theo NGƯỜI GỬI (mặc định 5 lần mỗi giờ), quá thì 429.
     * 3. Ghi một dòng; trả mã của nó.
     */
    @Transactional
    public FeedbackResponse create(Long userId, FeedbackRequest req) {
        if (req == null || req.type() == null || !TYPES.contains(req.type())) {
            throw invalid("type phải là SUGGESTION hoặc BUG");
        }
        List<String> areas = validAreas(req.areas());
        if (req.rating() != null && (req.rating() < 1 || req.rating() > 5)) {
            throw invalid("rating từ 1 đến 5");
        }
        String content = req.content() == null ? "" : req.content().strip();
        if (content.isEmpty() || content.length() > MAX_CONTENT) {
            throw invalid("Nội dung từ 1 đến " + MAX_CONTENT + " ký tự");
        }
        rateLimiter.check("rl:feedback:user:" + userId, perHour, Duration.ofHours(1));

        AppFeedback saved = feedback.save(new AppFeedback(userId, req.type(), areas,
                req.rating() == null ? null : req.rating().shortValue(), content));
        return new FeedbackResponse(saved.getId());
    }

    private static List<String> validAreas(List<String> areas) {
        if (areas == null || areas.isEmpty()) {
            return List.of();
        }
        Set<String> unique = new LinkedHashSet<>(areas);
        if (unique.size() != areas.size()) {
            throw invalid("areas không được trùng nhau");
        }
        if (unique.size() > AREAS.size() || !AREAS.containsAll(unique)) {
            throw invalid("areas chỉ nhận: " + AREAS);
        }
        return List.copyOf(unique);
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}

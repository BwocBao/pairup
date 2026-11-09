package com.pairup.feedback.service;

import com.pairup.common.error.ApiException;
import com.pairup.common.ratelimit.RateLimiter;
import com.pairup.common.storage.ImageStorage;
import com.pairup.common.storage.ImageStorageException;
import com.pairup.feedback.dto.FeedbackRequest;
import com.pairup.feedback.dto.FeedbackResponse;
import com.pairup.feedback.dto.ScreenshotResponse;
import com.pairup.feedback.entity.AppFeedback;
import com.pairup.feedback.repository.AppFeedbackRepository;
import com.pairup.user.service.AvatarImageProcessor;
import java.io.IOException;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * Góp ý và báo lỗi từ màn "Gửi góp ý". Chỉ lưu lại để nhóm phát triển đọc (web admin làm sau); không gửi thông báo cho ai.
 *
 * Giới hạn số lần gửi mỗi người mỗi giờ để màn này không bị dùng làm công cụ spam. Ảnh chụp màn hình (không bắt buộc) được đính kèm SAU khi gửi góp ý,
 * bằng API riêng (xem {@link #attachScreenshot}), vì góp ý gửi bằng JSON còn ảnh gửi bằng multipart.
 */
@Service
public class FeedbackService {

    private static final Set<String> TYPES = Set.of(AppFeedback.SUGGESTION, AppFeedback.BUG);
    private static final Set<String> AREAS = Set.of("LOGIN", "MATCHING", "AI_TUTOR", "CALL", "NOTIFICATION");
    private static final int MAX_CONTENT = 2000;

    private static final Logger log = LoggerFactory.getLogger(FeedbackService.class);

    private final AppFeedbackRepository feedback;
    private final RateLimiter rateLimiter;
    private final AvatarImageProcessor images;
    private final ImageStorage storage;

    @Value("${pairup.rate-limit.feedback-per-hour:5}") private int perHour;
    @Value("${pairup.rate-limit.feedback-screenshot-per-hour:10}") private int screenshotsPerHour;

    public FeedbackService(AppFeedbackRepository feedback, RateLimiter rateLimiter, AvatarImageProcessor images, ImageStorage storage) {
        this.feedback = feedback;
        this.rateLimiter = rateLimiter;
        this.images = images;
        this.storage = storage;
    }

    /** Tên logic của ảnh trong ImageStorage. Cố định theo mã góp ý nên đính kèm lại là ghi đè ảnh cũ (không sinh ảnh mồ côi). */
    static String imageName(Long feedbackId) {
        return "feedback/" + feedbackId;
    }

    /**
     * ĐÍNH KÈM ẢNH CHỤP MÀN HÌNH vào một góp ý đã gửi (app gửi góp ý trước, có ảnh thì gọi tiếp API này với mã vừa nhận). Các bước:
     * 1. Chỉ CHỦ góp ý mới đính kèm được. Góp ý của người khác hoặc không tồn tại đều báo 404 NOT_FOUND (không để lộ góp ý nào có thật).
     * 2. Giới hạn tần suất theo người gửi (mặc định 10 ảnh mỗi giờ), quá thì 429.
     * 3. Xử lý ảnh: nhìn nội dung file (JPEG hoặc PNG thật), chặn ảnh bom giải nén, thu nhỏ cạnh dài tối đa 1600, mã hóa lại JPEG (xóa EXIF). Lỗi thì 400 INVALID_IMAGE.
     * 4. Tải lên kho ảnh; lỗi thì 502 SCREENSHOT_UPLOAD_FAILED và góp ý giữ nguyên (đang có ảnh cũ thì ảnh cũ còn).
     * 5. Ghi đường dẫn vào góp ý (một câu lệnh ngắn).
     *
     * Cố ý KHÔNG đặt @Transactional ở đây (cùng lý do với AvatarService): gọi mạng sang kho ảnh có thể mất vài giây, không được giữ kết nối CSDL trong lúc đó.
     * Gửi lại ảnh cho cùng một góp ý là thay ảnh. Tài khoản bị xóa thì góp ý còn nhưng ảnh trên kho ảnh không bị xóa theo (tên cố định theo mã góp ý, không tăng thêm).
     */
    public ScreenshotResponse attachScreenshot(Long userId, Long feedbackId, MultipartFile file) {
        if (feedbackId == null || !feedback.existsByIdAndUserId(feedbackId, userId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy góp ý");
        }
        rateLimiter.check("rl:feedback-shot:user:" + userId, screenshotsPerHour, Duration.ofHours(1));

        byte[] raw;
        try {
            raw = file.getBytes();
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IMAGE", "Không đọc được tệp tải lên");
        }
        byte[] jpeg = images.toScreenshotJpeg(raw);

        String url;
        try {
            url = storage.upload(imageName(feedbackId), jpeg);
        } catch (ImageStorageException e) {
            log.warn("Không tải được ảnh chụp màn hình của góp ý {}: {}", feedbackId, e.toString());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "SCREENSHOT_UPLOAD_FAILED", "Không tải được ảnh lên, vui lòng thử lại sau");
        }
        feedback.setScreenshotUrl(feedbackId, url);
        return new ScreenshotResponse(feedbackId, url);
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

    /**
     * Kiểm tra danh sách khu vực của báo lỗi (chip LOGIN, MATCHING, AI_TUTOR, CALL, NOTIFICATION): có thể không chọn gì, không được trùng và chỉ nhận
     * các giá trị trong AREAS. Trả bản sao bất biến giữ nguyên thứ tự người dùng chọn.
     */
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

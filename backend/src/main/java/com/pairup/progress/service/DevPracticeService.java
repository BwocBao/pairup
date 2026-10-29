package com.pairup.progress.service;

import com.pairup.common.error.ApiException;
import com.pairup.progress.dto.DevPracticeRequest;
import com.pairup.progress.dto.DevPracticeResponse;
import com.pairup.progress.service.PracticeService.Kind;
import com.pairup.user.entity.User;
import com.pairup.user.repository.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * CÔNG CỤ PHÁT TRIỂN: giả lập "vừa luyện xong một buổi" để dựng và thử màn Mục tiêu hôm nay khi chưa có gia sư AI và gọi video thật.
 * Tắt mặc định (pairup.goal.dev-practice-enabled = false, biến môi trường PRACTICE_DEV). PHẢI tắt khi chạy thật: để mở thì ai cũng
 * tự cộng phút để gian lận chuỗi. Khi các chức năng thật gọi PracticeService.record thì bỏ hẳn lớp này.
 */
@Service
public class DevPracticeService {

    private final PracticeService practice;
    private final GoalService goals;
    private final UserRepository users;

    @Value("${pairup.goal.dev-practice-enabled:false}") private boolean enabled;

    public DevPracticeService(PracticeService practice, GoalService goals, UserRepository users) {
        this.practice = practice;
        this.goals = goals;
        this.users = users;
    }

    /**
     * Các bước: (0) kiểm tra đang bật; (1) kiểm tra theo loại (AI cần chủ đề, HUMAN cần người cùng luyện hợp lệ); (2) đổi "cách đây N ngày"
     * thành thời điểm kết thúc rồi gọi PracticeService.record như một buổi thật (mỗi lần gọi là một buổi riêng); (3) trả mục tiêu hôm nay.
     */
    public DevPracticeResponse add(long userId, DevPracticeRequest req) {
        checkEnabled();
        Kind kind = Kind.valueOf(req.kind());
        String topic = null;
        Long peerId = null;
        if (kind == Kind.AI) {
            if (req.topic() == null || req.topic().isBlank()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Buổi luyện AI cần có chủ đề (topic)");
            }
            topic = req.topic().trim();
        } else {
            if (req.peerId() == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Buổi luyện với người cần có người cùng luyện (peerId)");
            }
            if (req.peerId() == userId) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Không thể tự luyện với chính mình");
            }
            User peer = users.findById(req.peerId()).filter(User::isEmailVerified).orElseThrow(() ->
                    new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Không tìm thấy người dùng"));
            peerId = peer.getId();
        }
        Instant endedAt = Instant.now().minus(Duration.ofDays(req.daysAgo() == null ? 0 : req.daysAgo()));
        boolean counted = practice.record(new PracticeService.Practice(userId, kind, topic, peerId, req.seconds(), endedAt,
                "dev-" + UUID.randomUUID()));
        return new DevPracticeResponse(counted, goals.today(userId));
    }

    /** Xóa sạch dữ liệu luyện tập và chuỗi của mình để thử lại từ đầu. */
    public void reset(long userId) {
        checkEnabled();
        practice.resetAll(userId);
    }

    private void checkEnabled() {
        if (!enabled) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FEATURE_DISABLED", "Công cụ thử luyện tập chưa được bật trên máy chủ");
        }
    }
}

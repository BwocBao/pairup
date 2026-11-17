package com.pairup.activity;

import com.pairup.call.repository.DirectCallRepository;
import com.pairup.match.repository.MatchQueueRepository;
import com.pairup.match.repository.MatchSessionRepository;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * "MỖI NGƯỜI MỘT TRẠNG THÁI": một người không thể vừa chờ ghép, vừa nói với người lạ, vừa đang gọi bạn. Đặc tả mô tả năm trạng thái
 * (RANH, DANG_CHO, NOI_VOI_NGUOI, LUYEN_AI, GOI_BAN); ở đây trạng thái được SUY RA từ chính dữ liệu thay vì lưu thêm một bản ở nơi khác,
 * nên không bao giờ lệch nhau:
 * <ul>
 *   <li>có dòng trong hàng đợi ghép: ĐANG CHỜ</li>
 *   <li>có buổi ghép đang diễn ra: ĐANG NÓI VỚI NGƯỜI LẠ</li>
 *   <li>có cuộc gọi bạn đang đổ chuông (chưa hết hạn) hoặc đang nói: GỌI BẠN</li>
 *   <li>có buổi luyện với gia sư AI đang chạy (ai_session ACTIVE): LUYỆN AI</li>
 * </ul>
 * Không thuộc trạng thái nào là RẢNH. Điều kiện nào được thêm vào {@link #isBusy} thì mọi nơi dùng nó tự áp dụng.
 *
 * <p>Việc "kiểm tra rảnh rồi mới vào trạng thái mới" không gộp được thành một câu SQL, nên mọi nơi chuyển trạng thái (vào hàng đợi, tạo cuộc gọi bạn)
 * phải giữ KHÓA NGƯỜI DÙNG ({@link #lock}) trong lúc kiểm tra và ghi. Hai người cùng lúc muốn gọi nhau, hoặc một người vừa vào hàng đợi vừa
 * nhận cuộc gọi, sẽ xếp hàng qua khóa này.</p>
 */
@Component
public class UserActivity {

    private final DirectCallRepository calls;
    private final MatchQueueRepository queue;
    private final MatchSessionRepository matches;
    private final JdbcTemplate jdbc;

    public UserActivity(DirectCallRepository calls, MatchQueueRepository queue, MatchSessionRepository matches, JdbcTemplate jdbc) {
        this.calls = calls;
        this.queue = queue;
        this.matches = matches;
        this.jdbc = jdbc;
    }

    /** Người này đang chờ ghép, đang nói với người lạ, đang ở một cuộc gọi bạn, hoặc đang luyện với gia sư AI. */
    public boolean isBusy(Long userId, Instant now) {
        return isWaiting(userId) || isInRandomSession(userId) || isInDirectCall(userId, now) || isInAiSession(userId);
    }

    /** Người này có một buổi luyện AI đang chạy (chưa kết thúc, chưa bị đóng vì bỏ quên). */
    public boolean isInAiSession(Long userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM ai_session WHERE user_id = ? AND status = 'ACTIVE')", Boolean.class, userId));
    }

    public boolean isWaiting(Long userId) {
        return queue.existsByUserId(userId);
    }

    public boolean isInRandomSession(Long userId) {
        return matches.existsActiveOf(userId);
    }

    public boolean isInDirectCall(Long userId, Instant now) {
        return calls.existsActiveFor(userId, now);
    }

    /** Giữ khóa người dùng tới hết giao dịch hiện tại (xem DirectCallRepository.lockUser). Phải gọi trong một giao dịch. */
    public void lock(Long userId) {
        calls.lockUser(userId);
    }

    /** Khóa hai người theo thứ tự mã tăng dần để hai giao dịch khóa cùng một cặp không bế tắc. */
    public void lockBoth(Long a, Long b) {
        calls.lockUser(Math.min(a, b));
        calls.lockUser(Math.max(a, b));
    }
}

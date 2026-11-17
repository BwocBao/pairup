package com.pairup.match.service;

import com.pairup.activity.UserActivity;
import com.pairup.call.service.RtcTokenProvider;
import com.pairup.common.error.ApiException;
import com.pairup.match.repository.MatchQueueRepository;
import com.pairup.user.entity.User;
import com.pairup.user.entity.UserPreference;
import com.pairup.user.repository.UserRepository;
import com.pairup.user.service.SettingsService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * BƯỚC 1 của ghép cặp: vào và ra khỏi hàng đợi. Mỗi việc là MỘT giao dịch ngắn, commit ngay (người khác thấy mình trong hàng đợi liền);
 * việc tìm người ghép chạy SAU, ngoài giao dịch này (xem MatchMaker).
 *
 * Vào hàng đợi: chụp trình độ và bộ lọc hiện tại của người dùng vào dòng hàng đợi (đổi bộ lọc giữa chừng không ảnh hưởng lượt đang chờ).
 * Phải rảnh: đang trong cuộc gọi bạn thì 409 ALREADY_IN_CALL. Đã chờ rồi hoặc đã trong một buổi thì không làm gì (bấm lặp lại vô hại, xem {@link Joined}).
 */
@Service
public class MatchQueueService {

    /** Kết quả vào hàng đợi: đang chờ (mới vào hoặc đã chờ từ trước) hay đã ở trong một buổi ghép. */
    public enum Joined { WAITING, ALREADY_MATCHED }

    private final MatchQueueRepository queue;
    private final UserActivity activity;
    private final UserRepository users;
    private final SettingsService settings;
    private final RtcTokenProvider tokens;

    public MatchQueueService(MatchQueueRepository queue, UserActivity activity, UserRepository users, SettingsService settings,
                             RtcTokenProvider tokens) {
        this.queue = queue;
        this.activity = activity;
        this.users = users;
        this.settings = settings;
        this.tokens = tokens;
    }

    @Transactional
    public Joined join(Long me) {
        if (!tokens.isConfigured()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "CALL_NOT_CONFIGURED", "Máy chủ chưa cấu hình dịch vụ gọi video");
        }
        // giữ khóa người dùng: kiểm tra "rảnh" rồi mới vào hàng đợi, không ai chen vào giữa (ví dụ một cuộc gọi bạn tới đúng lúc này)
        activity.lock(me);
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        if (activity.isInRandomSession(me)) {
            return Joined.ALREADY_MATCHED;
        }
        if (activity.isWaiting(me)) {
            return Joined.WAITING;
        }
        if (activity.isInAiSession(me)) {
            throw new ApiException(HttpStatus.CONFLICT, "AI_SESSION_ACTIVE",
                    "Bạn đang luyện với gia sư AI; kết thúc buổi đó trước khi tìm bạn luyện");
        }
        if (activity.isInDirectCall(me, now)) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_IN_CALL",
                    "Bạn đang bận (đang trong một cuộc gọi); kết thúc cuộc gọi trước khi tìm bạn luyện");
        }
        User user = users.findById(me).orElseThrow();
        UserPreference p = settings.get(me);
        queue.enqueue(me, MatchLevels.groupOf(user.getLevel()), p.isMatchSame(), p.isMatchLower(), p.isMatchHigher(),
                String.join(",", p.getTopics()), now);
        return Joined.WAITING;
    }

    /**
     * Vì sao một người rời hàng đợi mà KHÔNG phải do được ghép (ghép xong do MatchPairer ghi, kết cục MATCHED). Tên giá trị được lưu thẳng vào
     * match_queue_log.outcome nên đừng đổi tên.
     */
    public enum Exit {
        /** Tự bấm hủy tìm. */
        CANCELLED,
        /** Mất kết nối quá lâu khi đang chờ, server rút khỏi hàng đợi (xem MatchMaker.sweep). */
        DISCONNECTED,
        /** Bị admin khóa khi đang chờ. */
        BANNED
    }

    /**
     * Rút khỏi hàng đợi và ghi nhật ký lý do ({@code why}). Trả true nếu đang chờ và đã rút, false nếu không ở trong hàng đợi
     * (rút lặp lại vô hại, và không ghi thêm dòng nhật ký nào).
     */
    @Transactional
    public boolean leave(Long me, Exit why) {
        return queue.dequeue(me, why.name(), Instant.now().truncatedTo(ChronoUnit.MICROS)) == 1;
    }
}

package com.pairup.notification.service;

import com.pairup.chat.dto.MessageResponse;
import com.pairup.chat.entity.DirectMessage;
import com.pairup.chat.repository.DirectMessageRepository;
import com.pairup.chat.service.MessageSentEvent;
import com.pairup.friend.service.FriendService.FriendRequested;
import com.pairup.friend.service.FriendService.FriendsMade;
import com.pairup.progress.service.LevelUpService;
import com.pairup.push.service.PushService;
import com.pairup.realtime.service.WebSocketSessionRegistry;
import com.pairup.user.entity.User;
import com.pairup.user.entity.UserPreference;
import com.pairup.user.repository.UserPreferenceRepository;
import com.pairup.user.repository.UserRepository;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * THÔNG BÁO ĐẨY (FCM) cho tin nhắn mới và kết bạn, để người đang TẮT HOẶC ĐỂ NỀN app vẫn biết. (Cuộc gọi đến có đường riêng: CallEventPublisher.)
 * Chạy SAU KHI giao dịch đã commit, nên không báo một việc mà database không có.
 *
 * BA ĐIỀU KIỆN để gửi cho một người (thiếu một là bỏ qua):
 *  1. Người đó KHÔNG có kết nối WebSocket. Đang mở app thì đã nhận sự kiện qua WebSocket rồi (DmEventPublisher, FriendEventPublisher), đẩy thêm là thừa.
 *  2. Người đó chưa tắt "Bật thông báo khi không mở app" (pushEnabled trong cài đặt). Chưa có dòng cài đặt thì coi như bật (mặc định). Riêng CUỘC GỌI ĐẾN
 *     không theo cờ này: tắt đi thì lỡ cuộc gọi mà không biết, nên vẫn đổ chuông.
 *  3. Người đó có ít nhất một máy đăng ký mã FCM (PushService tự bỏ qua nếu không có).
 *
 * LOẠI THÔNG BÁO (trường {@code type} trong tin dữ liệu; app tự dựng giao diện, xem docs/android-guide.md mục 6.9):
 *   MESSAGE        tin nhắn mới (chữ hoặc ảnh: messageType TEXT hoặc IMAGE, tin ảnh có preview "Đã gửi một ảnh"). Kèm tên người gửi, đoạn đầu tin và SỐ TIN CHƯA ĐỌC của cuộc trò chuyện đó: nhiều tin liên tiếp thì app chỉ cần
 *                  cập nhật MỘT thông báo theo conversationId ("Linh: 3 tin nhắn mới"). Khóa gộp "msg-&lt;conversationId&gt;": máy tắt lâu rồi bật lại chỉ nhận
 *                  tin mới nhất của mỗi cuộc trò chuyện, không nhận cả loạt. Tin nhắn KHÔNG ghi vào danh sách Thông báo (đã có màn Tin nhắn).
 *   FRIEND_REQUEST lời mời kết bạn (gửi cho người được mời).
 *   FRIEND_ACCEPTED được chấp nhận kết bạn (gửi cho người đã mời; người vừa bấm chấp nhận thì không cần). Từ chối thì không đẩy.
 *   LEVEL_UP       được tự nâng trình độ (kèm fromLevel, toLevel).
 *
 * Lỗi chỉ ghi log, không làm hỏng việc gửi tin hay kết bạn (đã lưu).
 */
@Component
public class NotificationPushPublisher {

    private static final Logger log = LoggerFactory.getLogger(NotificationPushPublisher.class);

    /** Đoạn đầu tin nhắn đưa vào thông báo: đủ để đọc lướt, không đẩy cả tin dài ra màn hình khóa. */
    static final int PREVIEW_CHARS = 100;
    /** Dòng xem trước của tin ảnh (tin ảnh không có chữ). */
    static final String IMAGE_PREVIEW = "Đã gửi một ảnh";

    private final PushService push;
    private final WebSocketSessionRegistry registry;
    private final UserPreferenceRepository prefs;
    private final UserRepository users;
    private final DirectMessageRepository messages;

    public NotificationPushPublisher(PushService push, WebSocketSessionRegistry registry, UserPreferenceRepository prefs,
                                     UserRepository users, DirectMessageRepository messages) {
        this.push = push;
        this.registry = registry;
        this.prefs = prefs;
        this.users = users;
        this.messages = messages;
    }

    /**
     * Tin nhắn mới: ưu tiên CAO (urgent = true, giao ngay cả khi máy đang ngủ) và chỉ sống 1 ngày (quá hạn thì tin đã cũ). Khóa gộp "msg-<cuộc trò chuyện>"
     * làm các tin cùng cuộc trò chuyện chưa kịp giao chỉ giữ tin mới nhất, nên máy tắt lâu mở lên không nhận một loạt thông báo.
     * AFTER_COMMIT: chỉ báo khi tin đã lưu thành công; fallbackExecution = true để vẫn chạy nếu sự kiện được phát ngoài giao dịch.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onMessage(MessageSentEvent e) {
        if (e.duplicate()) {
            return;     // tin gửi lại do mạng chập chờn: người nhận đã được báo ở lần đầu
        }
        try {
            MessageResponse m = e.message();
            Long to = e.recipientId();
            if (!wantsPush(to)) {
                return;
            }
            Map<String, String> data = new HashMap<>();
            data.put("type", "MESSAGE");
            data.put("conversationId", String.valueOf(m.conversationId()));
            data.put("messageId", String.valueOf(m.id()));
            putPerson(data, "sender", m.senderId());
            // tin ảnh không có chữ: hiện "Đã gửi một ảnh" thay cho chuỗi rỗng; messageType cho app biết đây là ảnh (TEXT hoặc IMAGE)
            data.put("messageType", m.type());
            data.put("preview", DirectMessage.IMAGE.equals(m.type()) ? IMAGE_PREVIEW : preview(m.content()));
            data.put("unreadCount", String.valueOf(unreadOf(m.conversationId(), to)));
            push.sendToUser(to, data, true, Duration.ofDays(1), "msg-" + m.conversationId());
        } catch (RuntimeException ex) {
            log.warn("Không dựng được thông báo đẩy tin nhắn: {}", ex.toString());
        }
    }

    /**
     * Có người mời kết bạn: ưu tiên thường (urgent = false, không cần đánh thức máy ngay), sống 7 ngày vì lời mời không gấp. Khóa gộp "friend-<cuộc trò chuyện>"
     * (onFriendsMade dùng cùng khóa) làm các thông báo kết bạn của cùng cuộc trò chuyện chưa kịp giao tới một máy chỉ giữ cái mới nhất.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onFriendRequested(FriendRequested e) {
        try {
            if (!wantsPush(e.recipientId())) {
                return;
            }
            Map<String, String> data = new HashMap<>();
            data.put("type", "FRIEND_REQUEST");
            data.put("conversationId", String.valueOf(e.conversationId()));
            putPerson(data, "user", e.requesterId());
            push.sendToUser(e.recipientId(), data, false, Duration.ofDays(7), "friend-" + e.conversationId());
        } catch (RuntimeException ex) {
            log.warn("Không dựng được thông báo đẩy lời mời kết bạn: {}", ex.toString());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onFriendsMade(FriendsMade e) {
        try {
            // người vừa bấm chấp nhận đang cầm máy, chỉ người đã mời từ trước mới cần được báo
            Long inviter = e.byUserId().equals(e.userAId()) ? e.userBId() : e.userAId();
            if (!wantsPush(inviter)) {
                return;
            }
            Map<String, String> data = new HashMap<>();
            data.put("type", "FRIEND_ACCEPTED");
            data.put("conversationId", String.valueOf(e.conversationId()));
            putPerson(data, "user", e.byUserId());
            push.sendToUser(inviter, data, false, Duration.ofDays(7), "friend-" + e.conversationId());
        } catch (RuntimeException ex) {
            log.warn("Không dựng được thông báo đẩy được chấp nhận kết bạn: {}", ex.toString());
        }
    }

    /**
     * Được tự nâng trình độ: ưu tiên thường, sống 7 ngày. Khóa gộp "level-up": nếu máy tắt lâu thì chỉ nhận thông báo mới nhất. Kèm trình độ cũ và mới
     * (fromLevel, toLevel) để app hiện "B1 → B2". Người đang mở app nhận popup qua bản nhận xét của buổi luyện vừa kết thúc nên không cần đẩy.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onLevelUp(LevelUpService.LevelUp e) {
        try {
            if (!wantsPush(e.userId())) {
                return;
            }
            Map<String, String> data = new HashMap<>();
            data.put("type", "LEVEL_UP");
            data.put("fromLevel", e.fromLevel());
            data.put("toLevel", e.toLevel());
            push.sendToUser(e.userId(), data, false, Duration.ofDays(7), "level-up");
        } catch (RuntimeException ex) {
            log.warn("Không dựng được thông báo đẩy lên trình độ: {}", ex.toString());
        }
    }

    /** Điều kiện 1 và 2 ở đầu lớp: không có WebSocket đang mở, và chưa tắt thông báo đẩy. */
    private boolean wantsPush(Long userId) {
        if (registry.isOnline(userId)) {
            return false;
        }
        return prefs.findById(userId).map(UserPreference::isPushEnabled).orElse(true);
    }

    /** Thêm {@code <prefix>Id}, {@code <prefix>Name}, {@code <prefix>Avatar} (rỗng nếu không có ảnh; người đã xóa tài khoản hiện "Người dùng"). */
    private void putPerson(Map<String, String> data, String prefix, Long userId) {
        User u = users.findById(userId).orElse(null);
        data.put(prefix + "Id", String.valueOf(userId));
        data.put(prefix + "Name", u == null ? "Người dùng" : u.getDisplayName());
        data.put(prefix + "Avatar", u == null || u.getAvatarUrl() == null ? "" : u.getAvatarUrl());
    }

    private long unreadOf(Long conversationId, Long me) {
        return messages.countUnread(java.util.List.of(conversationId), me).stream().findFirst()
                .map(DirectMessageRepository.UnreadCount::getCnt).orElse(1L);
    }

    /** Cắt theo ĐIỂM MÃ (không cắt giữa cặp thay thế của emoji), thêm "…" khi bị cắt. */
    static String preview(String content) {
        if (content == null) {
            return "";
        }
        String oneLine = content.strip().replaceAll("\\s+", " ");
        if (oneLine.codePointCount(0, oneLine.length()) <= PREVIEW_CHARS) {
            return oneLine;
        }
        return oneLine.substring(0, oneLine.offsetByCodePoints(0, PREVIEW_CHARS - 1)) + "…";
    }
}

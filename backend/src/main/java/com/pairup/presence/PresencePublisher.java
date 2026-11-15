package com.pairup.presence;

import com.pairup.chat.service.UserBlockedEvent;
import com.pairup.friend.service.FriendService.FriendRemoved;
import com.pairup.friend.service.FriendService.FriendsMade;
import com.pairup.presence.dto.PresenceEvent;
import com.pairup.realtime.service.PresenceChanged;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * ĐẨY TRẠNG THÁI ONLINE cho BẠN BÈ qua WebSocket (kênh riêng /user/queue/presence, sự kiện {@link PresenceEvent}). Quy tắc ai thấy ai: xem {@link PresenceService}.
 *
 * Khi nào đẩy:
 *  - Người dùng vừa online (kết nối đầu tiên): báo NGAY cho bạn bè đang online, nếu họ cho phép hiện trạng thái.
 *  - Người dùng vừa offline (kết nối cuối cùng đóng): CHỜ {@code pairup.presence.offline-grace} (mặc định 10 giây) rồi mới báo, và chỉ báo nếu lúc đó vẫn chưa nối lại.
 *    Nhờ vậy mạng chập chờn hoặc app nối lại nhanh không làm chấm xanh của bạn bè nhấp nháy.
 *  - Người dùng đổi công tắc "Hiện trạng thái online": tắt thì báo offline ngay, bật mà đang online thì báo online.
 *  - Hai người vừa thành bạn: mỗi người nhận trạng thái của người kia; hủy bạn hoặc chặn thì mỗi người nhận "offline" của người kia để chấm biến mất.
 *
 * Việc nặng (truy vấn danh sách bạn) chạy trên một luồng riêng để không chặn luồng đang xử lý kết nối WebSocket. Không giữ danh sách "đã báo ai": báo trùng
 * (ví dụ bật lại công tắc khi bạn bè đã thấy online) là vô hại vì app chỉ đặt lại chấm xanh. Chỉ lịch chờ báo offline nằm trong RAM của máy chủ này; khởi động lại
 * thì mất, app tự đồng bộ lại bằng danh sách cuộc trò chuyện khi nối lại. Lỗi đẩy chỉ ghi log.
 * Người offline không nhận gì (app lấy trạng thái từ danh sách cuộc trò chuyện khi mở), nên chỉ đẩy cho bạn bè ĐANG có kết nối.
 */
@Component
public class PresencePublisher {

    private static final Logger log = LoggerFactory.getLogger(PresencePublisher.class);
    private static final String QUEUE = "/queue/presence";

    private final SimpMessagingTemplate messaging;
    private final PresenceService presence;
    private final PresenceStore store;
    private final Duration offlineGrace;

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "presence-publisher");
        t.setDaemon(true);
        return t;
    });
    /** Lịch "báo offline" đang chờ, theo từng người; nối lại trong lúc chờ thì hủy. */
    private final ConcurrentMap<Long, ScheduledFuture<?>> pendingOffline = new ConcurrentHashMap<>();

    public PresencePublisher(SimpMessagingTemplate messaging, PresenceService presence, PresenceStore store,
                             @Value("${pairup.presence.offline-grace:PT10S}") Duration offlineGrace) {
        this.messaging = messaging;
        this.presence = presence;
        this.store = store;
        this.offlineGrace = offlineGrace;
    }

    @PreDestroy
    void shutdown() {
        scheduler.shutdownNow();
    }

    // ------------------------------------------------------------------ nghe sự kiện

    /** Kết nối đầu tiên hoặc cuối cùng của một người. Chạy trong luồng xử lý kết nối nên chỉ đặt lịch, không truy vấn. */
    @EventListener
    public void onConnectionChanged(PresenceChanged e) {
        Long user = e.userId();
        if (e.online()) {
            // Nối lại trong lúc đang chờ báo offline: bạn bè chưa hề thấy offline nên không cần báo online lại
            if (!cancelPending(user)) {
                submit(() -> announceOnline(user));
            }
        } else {
            cancelPending(user);
            pendingOffline.put(user, scheduler.schedule(guarded(() -> announceOfflineIfStillGone(user)), offlineGrace.toMillis(), TimeUnit.MILLISECONDS));
        }
    }

    /** Đổi công tắc riêng tư: tắt thì rút lại trạng thái online, bật mà đang online thì báo online. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onVisibilityChanged(PresenceVisibilityChanged e) {
        Long user = e.userId();
        submit(() -> {
            if (e.visible()) {
                announceOnline(user);
            } else {
                withdraw(user);
            }
        });
    }

    /** Hai người vừa thành bạn: mỗi người nhận trạng thái online hiện tại của người kia. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onFriendsMade(FriendsMade e) {
        submit(() -> {
            tellIfOnline(e.userAId(), e.userBId());
            tellIfOnline(e.userBId(), e.userAId());
        });
    }

    /** Hủy bạn: hai bên không còn thấy nhau online, nên mỗi bên nhận "offline" của người kia. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onFriendRemoved(FriendRemoved e) {
        submit(() -> {
            send(e.byUserId(), PresenceEvent.of(e.otherUserId(), false));
            send(e.otherUserId(), PresenceEvent.of(e.byUserId(), false));
        });
    }

    /** Chặn: hai bên không còn thấy nhau online. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onBlocked(UserBlockedEvent e) {
        submit(() -> {
            send(e.blockerId(), PresenceEvent.of(e.blockedId(), false));
            send(e.blockedId(), PresenceEvent.of(e.blockerId(), false));
        });
    }

    // ------------------------------------------------------------------ việc chạy trên luồng riêng

    /** Báo online cho bạn bè đang online, nếu người này đang có kết nối và cho phép hiện trạng thái. */
    private void announceOnline(Long user) {
        if (presence.isVisiblyOnline(user)) {
            broadcastToOnlineFriends(user, true);
        }                                             // không thì: chưa/không còn kết nối, hoặc đang ẩn trạng thái
    }

    /** Hết thời gian chờ: nếu vẫn chưa nối lại thì mới báo offline cho bạn bè. */
    private void announceOfflineIfStillGone(Long user) {
        pendingOffline.remove(user);
        if (store.isOnline(user)) {
            return;
        }
        withdraw(user);
    }

    /** Rút lại trạng thái online bằng cách báo offline cho bạn bè đang online (báo cả khi họ chưa thấy online: vô hại). */
    private void withdraw(Long user) {
        broadcastToOnlineFriends(user, false);
    }

    private void tellIfOnline(Long viewer, Long subject) {
        if (store.isOnline(viewer) && presence.isVisiblyOnline(subject)) {
            send(viewer, PresenceEvent.of(subject, true));
        }
    }

    private void broadcastToOnlineFriends(Long user, boolean online) {
        try {
            List<Long> friends = presence.friendIdsOf(user);
            PresenceEvent event = PresenceEvent.of(user, online);
            for (Long friend : friends) {
                if (store.isOnline(friend)) {
                    send(friend, event);
                }
            }
        } catch (RuntimeException ex) {
            log.warn("Không đẩy được trạng thái online của người dùng {}: {}", user, ex.toString());
        }
    }

    private void send(Long recipient, PresenceEvent event) {
        try {
            messaging.convertAndSendToUser(String.valueOf(recipient), QUEUE, event);
        } catch (RuntimeException ex) {
            log.warn("Không đẩy được sự kiện PRESENCE cho người dùng {}: {}", recipient, ex.toString());
        }
    }

    /** Hủy lịch báo offline đang chờ của người này. Trả true nếu có lịch và đã hủy kịp (chưa chạy). */
    private boolean cancelPending(Long user) {
        ScheduledFuture<?> pending = pendingOffline.remove(user);
        return pending != null && pending.cancel(false);
    }

    /** Hủy mọi lịch đang chờ. Dùng cho test: mã người dùng được dùng lại giữa các test nên lịch của test trước không được rơi vào test sau. */
    public void reset() {
        pendingOffline.values().forEach(f -> f.cancel(false));
        pendingOffline.clear();
    }

    /** Bọc tác vụ để một lỗi bất ngờ chỉ ghi log, không làm chết luồng đẩy trạng thái. */
    private static Runnable guarded(Runnable task) {
        return () -> {
            try {
                task.run();
            } catch (RuntimeException ex) {
                log.warn("Lỗi khi đẩy trạng thái online: {}", ex.toString());
            }
        };
    }

    private void submit(Runnable task) {
        try {
            scheduler.execute(guarded(task));
        } catch (RuntimeException ex) {
            log.warn("Không đặt được lịch đẩy trạng thái online: {}", ex.toString());   // đang tắt máy chủ
        }
    }
}

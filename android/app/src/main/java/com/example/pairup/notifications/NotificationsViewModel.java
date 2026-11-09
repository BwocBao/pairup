package com.example.pairup.notifications;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import com.example.pairup.R;
import com.example.pairup.core.Event;
import com.example.pairup.core.RelativeTime;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.data.ChatRealtime;
import com.example.pairup.data.NotificationRepository;
import com.example.pairup.network.ApiModels.Conversation;
import com.example.pairup.network.ApiModels.NotificationItem;
import com.example.pairup.network.ApiModels.NotificationPage;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Màn Thông báo: danh sách từ {@code GET /api/notifications} (phân trang theo mã, lọc "Tất cả" / "Chưa đọc" ở server), đánh dấu đã đọc, và trả lời
 * lời mời kết bạn ngay trên thẻ.
 *
 * <p>Tự tải lại khi: mở màn, nối lại WebSocket, hoặc có sự kiện kết bạn / cuộc gọi (kênh {@code /user/queue/friend}, {@code /user/queue/call}); các
 * sự kiện dồn dập được gom lại (chờ 300 ms). Mỗi lần tải ghi một số thứ tự để câu trả lời đến muộn (cũ hơn) không đè lên kết quả mới.</p>
 */
public class NotificationsViewModel extends AndroidViewModel {

    private static final int PAGE = 30;
    private static final long REFRESH_DEBOUNCE_MS = 300;

    private final NotificationRepository repository = new NotificationRepository();
    private final ChatRealtime realtime = ChatRealtime.get();
    private final Handler main = new Handler(Looper.getMainLooper());

    /** Thông báo đã tải từ server (thô), mới nhất trước. */
    private final List<NotificationItem> raw = new ArrayList<>();
    private boolean unreadOnly;
    private boolean hasMore;
    private boolean loadingMore;
    private int requestSeq;

    private final MutableLiveData<List<AppNotification>> items = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<Boolean> loaded = new MutableLiveData<>(false);
    private final MutableLiveData<Event<String>> error = new MutableLiveData<>();

    private final Runnable refreshTask = this::refresh;
    private final ChatRealtime.Listener listener = new ChatRealtime.Listener() {
        @Override
        public void onConnected() {
            scheduleRefresh();
        }

        @Override
        public void onNotificationHint() {
            scheduleRefresh();
        }
    };

    public NotificationsViewModel(@NonNull Application application) {
        super(application);
        realtime.addListener(listener);
        refresh();
    }

    public LiveData<List<AppNotification>> getItems() {
        return items;
    }

    /** true sau lần tải đầu tiên thành công: lúc đó danh sách rỗng mới có nghĩa là "chưa có thông báo". */
    public LiveData<Boolean> getLoaded() {
        return loaded;
    }

    public LiveData<Event<String>> getError() {
        return error;
    }

    public boolean isUnreadOnly() {
        return unreadOnly;
    }

    // ------------------------------------------------------------------ tải

    public void setUnreadOnly(boolean unreadOnly) {
        if (this.unreadOnly != unreadOnly) {
            this.unreadOnly = unreadOnly;
            refresh();
        }
    }

    /** Tải lại từ đầu (trang mới nhất). */
    public void refresh() {
        int seq = ++requestSeq;
        repository.page(unreadOnly, null, PAGE, new AuthRepository.Callback<NotificationPage>() {
            @Override
            public void onSuccess(NotificationPage page) {
                if (seq != requestSeq) {
                    return;     // đã có lần tải mới hơn
                }
                raw.clear();
                raw.addAll(page.items);
                hasMore = page.hasMore;
                loaded.setValue(true);
                publish();
            }

            @Override
            public void onError(String message) {
                if (seq == requestSeq) {
                    error.setValue(new Event<>(message));
                }
            }
        });
    }

    /** Cuộn tới cuối: tải trang cũ hơn (trước dòng cuối). */
    public void loadMore() {
        if (!hasMore || loadingMore || raw.isEmpty()) {
            return;
        }
        loadingMore = true;
        int seq = requestSeq;
        long before = raw.get(raw.size() - 1).id;
        repository.page(unreadOnly, before, PAGE, new AuthRepository.Callback<NotificationPage>() {
            @Override
            public void onSuccess(NotificationPage page) {
                loadingMore = false;
                if (seq != requestSeq) {
                    return;     // trong lúc chờ đã tải lại từ đầu
                }
                raw.addAll(page.items);
                hasMore = page.hasMore;
                publish();
            }

            @Override
            public void onError(String message) {
                loadingMore = false;
                error.setValue(new Event<>(message));
            }
        });
    }

    private void scheduleRefresh() {
        main.removeCallbacks(refreshTask);
        main.postDelayed(refreshTask, REFRESH_DEBOUNCE_MS);
    }

    // ------------------------------------------------------------------ đã đọc

    /** Một thông báo được chạm vào: đánh dấu đã đọc ngay trên màn hình, gửi lên server; lỗi thì tải lại để khớp server. */
    public void markRead(@NonNull AppNotification notification) {
        if (!notification.unread) {
            return;
        }
        NotificationItem item = find(notification.id);
        if (item != null) {
            item.read = true;
            if (unreadOnly) {
                raw.remove(item);          // đang lọc "Chưa đọc": thẻ đã đọc biến mất khỏi danh sách
            }
            publish();
        }
        repository.markRead(notification.id, new AuthRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void data) {
            }

            @Override
            public void onError(String message) {
                refresh();
            }
        });
    }

    /** "Đánh dấu tất cả đã đọc": gọi server rồi tải lại danh sách để lấy trạng thái thật (không tự sửa cục bộ). */
    public void markAllRead() {
        repository.markAllRead(new AuthRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void data) {
                refresh();
            }

            @Override
            public void onError(String message) {
                error.setValue(new Event<>(message));
            }
        });
    }

    // ------------------------------------------------------------------ trả lời lời mời kết bạn

    /** Chấp nhận lời mời kết bạn của thẻ này. Xong thì thẻ hết nút, đánh dấu đã đọc, và danh sách tải lại (có thêm dòng "đã là bạn"). */
    public void acceptFriend(@NonNull AppNotification notification) {
        answerFriend(notification, true);
    }

    public void declineFriend(@NonNull AppNotification notification) {
        answerFriend(notification, false);
    }

    private void answerFriend(AppNotification notification, boolean accept) {
        if (notification.conversationId == null) {
            return;
        }
        AuthRepository.Callback<Conversation> done = new AuthRepository.Callback<Conversation>() {
            @Override
            public void onSuccess(Conversation data) {
                com.example.pairup.push.PushNotifier.cancelFriend(getApplication(), notification.conversationId);
                // server không tự đánh dấu đã đọc khi trả lời lời mời
                repository.markRead(notification.id, new AuthRepository.Callback<Void>() {
                    @Override
                    public void onSuccess(Void ignored) {
                        refresh();
                    }

                    @Override
                    public void onError(String message) {
                        refresh();
                    }
                });
            }

            @Override
            public void onError(String message) {
                error.setValue(new Event<>(message));
                refresh();      // ví dụ lời mời đã được xử lý ở máy khác: tải lại để hết nút
            }
        };
        if (accept) {
            repository.acceptFriend(notification.conversationId, done);
        } else {
            repository.declineFriend(notification.conversationId, done);
        }
    }

    // ------------------------------------------------------------------ dựng danh sách hiển thị

    @Nullable
    private NotificationItem find(long id) {
        for (NotificationItem n : raw) {
            if (n.id == id) {
                return n;
            }
        }
        return null;
    }

    /** Đổi danh sách thô của server ({@code raw}) thành các dòng hiển thị tại thời điểm hiện tại (câu chữ, giờ, nút bấm). Gọi lại mỗi khi {@code raw} đổi. */
    private void publish() {
        Application app = getApplication();
        Instant now = Instant.now();
        LocalDate today = LocalDate.now();
        List<AppNotification> out = new ArrayList<>(raw.size());
        for (NotificationItem n : raw) {
            out.add(toUi(app, n, now, today));
        }
        items.setValue(out);
    }

    static AppNotification toUi(Application app, NotificationItem n, Instant now, LocalDate today) {
        String actor = n.actor == null || n.actor.displayName == null ? app.getString(R.string.notification_unknown_actor) : n.actor.displayName;
        String type = n.type == null ? "" : n.type;
        @StringRes int messageRes;
        AppNotification.Badge badge = AppNotification.Badge.NONE;
        List<NotificationAction> actions = null;
        switch (type) {
            case "FRIEND_REQUEST":
                messageRes = R.string.notification_friend_request;
                if (!n.resolved && n.conversationId != null) {
                    actions = List.of(
                            new NotificationAction(NotificationAction.Style.ACCEPT, R.string.notification_action_accept, 0),
                            new NotificationAction(NotificationAction.Style.DECLINE, R.string.notification_action_decline, 0));
                }
                break;
            case "FRIEND_ACCEPTED":
                messageRes = R.string.notification_friend_accepted;
                break;
            case "FRIEND_DECLINED":
                messageRes = R.string.notification_friend_declined;
                break;
            case "MISSED_CALL":
                messageRes = R.string.notification_missed_call;
                badge = AppNotification.Badge.MISSED_CALL;
                // nút chỉ còn ở cuộc gọi lỡ mới nhất và chưa liên lạc lại được; server đặt resolved khi đã gọi lại xong hoặc có cuộc gọi lỡ mới hơn
                if (!n.resolved && n.conversationId != null) {
                    actions = List.of(new NotificationAction(NotificationAction.Style.INVITE,
                            R.string.notification_action_invite_again, R.drawable.ic_notification_invite));
                }
                break;
            default:
                messageRes = R.string.notification_unknown;
                break;
        }
        Instant created = parse(n.createdAt);
        return new AppNotification(n.id, type, n.actor == null ? 0 : n.actor.id, n.conversationId,
                sectionOf(created, today), actor, app.getString(messageRes), RelativeTime.format(n.createdAt, now),
                n.actor == null ? null : n.actor.avatarUrl, badge, actions, !n.read);
    }

    @Nullable
    private static Instant parse(@Nullable String iso) {
        try {
            return iso == null ? null : Instant.parse(iso);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Nhóm theo ngày của MÁY: hôm nay, hôm qua, cũ hơn. Giờ không đọc được thì xếp vào "Cũ hơn". */
    @StringRes
    static int sectionOf(@Nullable Instant created, LocalDate today) {
        if (created == null) {
            return R.string.notification_section_older;
        }
        LocalDate day = created.atZone(ZoneId.systemDefault()).toLocalDate();
        if (day.equals(today)) {
            return R.string.notification_section_today;
        }
        if (day.equals(today.minusDays(1))) {
            return R.string.notification_section_yesterday;
        }
        return R.string.notification_section_older;
    }

    @Override
    protected void onCleared() {
        realtime.removeListener(listener);
        main.removeCallbacks(refreshTask);
    }
}

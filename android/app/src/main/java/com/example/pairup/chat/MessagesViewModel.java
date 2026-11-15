package com.example.pairup.chat;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import com.example.pairup.R;
import com.example.pairup.core.Event;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.data.ChatRealtime;
import com.example.pairup.data.ChatRepository;
import com.example.pairup.network.ApiModels.Conversation;
import com.example.pairup.network.ApiModels.DmEvent;
import com.example.pairup.network.ApiModels.PresenceEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Danh sách cuộc trò chuyện của tab Tin nhắn và màn Tìm chat: lấy từ {@code GET /api/conversations}, tự tải lại khi có sự kiện thời gian thực
 * (tin mới, xác nhận, đã đọc) hoặc khi nối lại mạng. Các sự kiện dồn dập được gom lại (chờ 300 ms) để không gọi API liên tục.
 *
 * <p>Cuộc trò chuyện với người lạ vừa ghép cặp mà chưa ai nhắn bị server ẩn; có tin đầu tiên là nó hiện ra ở lần tải lại kế tiếp.</p>
 */
public class MessagesViewModel extends AndroidViewModel {

    private static final long REFRESH_DEBOUNCE_MS = 300;

    private final ChatRepository repository = new ChatRepository();
    private final ChatRealtime realtime = ChatRealtime.get();
    private final Handler main = new Handler(Looper.getMainLooper());

    private final MutableLiveData<List<ChatConversation>> conversations = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<Boolean> loaded = new MutableLiveData<>(false);
    private final MutableLiveData<Event<String>> error = new MutableLiveData<>();

    private final Runnable refreshTask = this::refresh;
    private final ChatRealtime.Listener listener = new ChatRealtime.Listener() {
        @Override
        public void onConnected() {
            scheduleRefresh();
        }

        @Override
        public void onDmEvent(@NonNull DmEvent event) {
            // TYPING không đổi gì trong danh sách
            if (!"TYPING".equals(event.type)) {
                scheduleRefresh();
            }
        }

        /** Một người bạn vừa online hoặc offline: đổi chấm xanh của dòng đó ngay, không cần tải lại cả danh sách. */
        @Override
        public void onPresenceEvent(@NonNull PresenceEvent event) {
            List<ChatConversation> current = conversations.getValue();
            if (current == null) {
                return;
            }
            List<ChatConversation> updated = PresenceUpdates.apply(current, event.userId, event.online);
            if (updated != current) {
                conversations.setValue(updated);
            }
        }
    };

    public MessagesViewModel(@NonNull Application application) {
        super(application);
        realtime.addListener(listener);
        refresh();
    }

    public LiveData<List<ChatConversation>> getConversations() {
        return conversations;
    }

    /** true sau lần tải đầu tiên thành công: lúc đó danh sách rỗng mới có nghĩa là "chưa có cuộc trò chuyện nào". */
    public LiveData<Boolean> getLoaded() {
        return loaded;
    }

    public LiveData<Event<String>> getError() {
        return error;
    }

    /** Tải lại toàn bộ danh sách từ server (nguồn sự thật) rồi đổi sang dạng hiển thị. Gọi khi mở màn và (qua scheduleRefresh) khi có sự kiện thời gian thực. */
    public void refresh() {
        repository.conversations(new AuthRepository.Callback<List<Conversation>>() {
            @Override
            public void onSuccess(List<Conversation> data) {
                List<ChatConversation> ui = new ArrayList<>(data.size());
                for (Conversation c : data) {
                    ui.add(toUi(c));
                }
                conversations.setValue(ui);
                loaded.setValue(true);
            }

            @Override
            public void onError(String message) {
                error.setValue(new Event<>(message));
            }
        });
    }

    /** Gom nhiều sự kiện dồn dập thành MỘT lần tải: hủy lần hẹn trước rồi hẹn lại sau REFRESH_DEBOUNCE_MS (kỹ thuật "debounce"). */
    private void scheduleRefresh() {
        main.removeCallbacks(refreshTask);
        main.postDelayed(refreshTask, REFRESH_DEBOUNCE_MS);
    }

    /**
     * Đổi một cuộc trò chuyện của server thành dòng hiển thị: xem trước tin cuối (tin của mình thêm tiền tố "Bạn:"), giờ tương đối, và chữ cái đầu làm ảnh thay thế
     * khi chưa có ảnh đại diện (lấy theo ĐIỂM MÃ để không cắt đôi emoji hay chữ có dấu). Người kia đã xóa tài khoản thì peer là null nên có giá trị dự phòng.
     */
    private ChatConversation toUi(Conversation c) {
        Application app = getApplication();
        String name = c.peer == null || c.peer.displayName == null ? "?" : c.peer.displayName;
        long peerId = c.peer == null ? 0 : c.peer.id;
        String preview;
        ChatAppointment.Appointment appointment = c.lastMessage == null
                ? null : ChatAppointment.parse(c.lastMessage.content);
        if (c.lastMessage == null) {
            preview = app.getString(R.string.chat_preview_none);
        } else if (appointment != null) {
            String text = ChatAppointment.preview(app, appointment);
            preview = c.lastMessage.senderId != peerId
                    ? app.getString(R.string.chat_preview_you, text) : text;
        } else {
            // Tin cuối là ảnh hoặc đã thu hồi thì không có chữ: dùng câu thay thế "[Ảnh]" / "Tin nhắn đã được thu hồi" (xem MessageRules.previewKind)
            String kind = MessageRules.previewKind(c.lastMessage.deleted, c.lastMessage.type);
            String text = "DELETED".equals(kind) ? app.getString(R.string.chat_preview_deleted)
                    : "IMAGE".equals(kind) ? app.getString(R.string.chat_preview_image)
                    : c.lastMessage.content;
            preview = c.lastMessage.senderId != peerId ? app.getString(R.string.chat_preview_you, text) : text;
        }
        String time = ChatTimes.listTime(app, c.lastMessageAt != null ? c.lastMessageAt : c.createdAt);
        String letter = name.isEmpty() ? "?" : new String(Character.toChars(name.codePointAt(0))).toUpperCase();
        return new ChatConversation(c.id, peerId, name, preview, time, c.peer == null ? null : c.peer.avatarUrl, letter,
                c.unreadCount > 0, c.peerOnline,
                c.blockStatus == null ? "NONE" : c.blockStatus, c.friendStatus == null ? "NONE" : c.friendStatus);
    }

    @Override
    protected void onCleared() {
        realtime.removeListener(listener);
        main.removeCallbacks(refreshTask);
    }
}

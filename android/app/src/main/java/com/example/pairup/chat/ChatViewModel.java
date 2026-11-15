package com.example.pairup.chat;

import android.app.Application;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import com.example.pairup.R;
import com.example.pairup.core.Event;
import com.example.pairup.core.ImageCompressor;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.data.ChatRealtime;
import com.example.pairup.data.ChatRepository;
import com.example.pairup.network.ApiModels.DmEvent;
import com.example.pairup.network.ApiModels.PresenceEvent;
import com.example.pairup.network.ApiModels.MarkReadResponse;
import com.example.pairup.network.ApiModels.Message;
import com.example.pairup.network.ApiModels.MessagePage;
import com.example.pairup.network.ApiModels.WsError;
import java.time.Instant;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Một đoạn chat: tải lịch sử, gửi và nhận tin thời gian thực, đã đọc, đang nhập, kết bạn, hủy bạn, chặn.
 *
 * <p><b>Kết bạn và hủy bạn:</b> trạng thái nằm trong {@code friendStatus} (NONE, REQUEST_SENT, REQUEST_RECEIVED, FRIENDS; server là nguồn sự thật).
 * {@link #refreshFriend} lấy trạng thái từ danh sách cuộc trò chuyện khi mở chat, khi WebSocket nối lại và khi có sự kiện kết bạn
 * ({@code onNotificationHint}), nên bên kia chấp nhận thì thanh kết bạn của mình tự đổi. Các nút gọi API rồi cập nhật ngay từ kết quả:
 * "Kết bạn" -> {@link #sendFriendRequest}, "Chấp nhận" -> {@link #acceptFriend}, "Từ chối" -> {@link #declineFriend} (cùng đi qua {@code answerFriend}, thành công
 * thì còn gỡ thông báo kết bạn trên thanh trạng thái), "Hủy bạn" (menu chat) -> {@link #unfriend}. {@code ChatFragment} dựa vào {@code friendStatus} để
 * hiện thanh kết bạn, và khi chưa là FRIENDS thì làm mờ nút gọi video và báo một dòng thay vì gọi (server vẫn chặn lại bằng 403 NOT_FRIENDS).</p>
 *
 * <p><b>Chặn:</b> {@link #block} gọi API chặn; trạng thái NONE, BLOCKED_BY_ME, BLOCKED_ME quyết định hiện ô nhập hay khung "đã chặn". Chặn giữa chừng một
 * cuộc gọi thì server tự kết thúc cuộc gọi đó (xem CallService.onBlocked ở backend).</p>
 *
 * <p><b>Nguyên tắc (xem docs/android-guide.md mục 6.4, 6.5):</b></p>
 * <ul>
 *   <li>Gửi: tạo {@code clientMsgId} (UUID), hiện tin ngay với trạng thái "đang gửi", gửi qua WebSocket; nhận ACK có cùng {@code clientMsgId}
 *       thì đổi sang tin thật. Chưa nối được thì giữ "đang gửi" và gửi lại lúc nối xong. Quá 15 giây không có ACK thì đánh dấu lỗi, chạm để gửi lại
 *       (gửi lại đúng {@code clientMsgId} cũ nên server không tạo tin thứ hai).</li>
 *   <li>Mọi tin sắp theo mã tin của server, loại trùng theo mã và theo {@code clientMsgId}: tin có thể đến sai thứ tự hoặc hai lần (ACK + lấy bù).</li>
 *   <li>Mỗi lần nối lại WebSocket: gửi lại tin đang chờ và LẤY BÙ tin đã lỡ ({@code after = mã tin lớn nhất đã có}).</li>
 *   <li>Tin của ai: so {@code senderId} với mã người kia ({@code peerId}); cuộc trò chuyện luôn chỉ có hai người.</li>
 *   <li>Dịch: tin chữ không phải tiếng Việt có hàng "Dịch" ({@link #onTranslate}); bản dịch chạy trên máy bằng
 *       {@link ChatTranslation} và được giữ theo khóa tin để không mất khi danh sách được dựng lại.</li>
 * </ul>
 */
public class ChatViewModel extends AndroidViewModel {

    private static final int PAGE = 30;
    private static final long SEND_TIMEOUT_MS = 15_000;
    private static final long TYPING_EXPIRE_MS = 5_000;
    private static final long TYPING_SEND_INTERVAL_MS = 3_000;

    /** Một tin trong bộ nhớ. {@code id} = 0 khi tin chưa được server xác nhận. */
    private static final class Msg {
        long id;
        String clientMsgId;
        boolean mine;
        String content;
        Instant createdAt;
        boolean peerSeen;
        ChatMessage.Status status = ChatMessage.Status.NONE;
        long localSeq;
        /** Tin ảnh (type = IMAGE). */
        boolean image;
        /** Ảnh trên server (khi đã gửi xong). */
        String imageUrl;
        /** Ảnh vừa chọn trên máy: hiện ngay lúc đang tải lên, và để gửi lại khi lỗi (nén lại từ đây). null khi tin đã có imageUrl. */
        Uri localImage;
        boolean edited;
        boolean deleted;
    }

    /** Trạng thái hàng "Dịch" của một tin; sống qua các lần {@link #rebuild()} nhờ được giữ theo khóa tin. */
    private static final class TranslationState {
        /** Nội dung lúc bắt đầu nhận diện; tin bị sửa thì nội dung khác nên phải xóa bản dịch cũ. */
        String text;
        /** Ngôn ngữ nguồn dịch được; null khi tin là tiếng Việt, không nhận ra, hoặc chưa nhận diện xong. */
        String sourceLanguage;
        /** Đã hỏi nhận diện ngôn ngữ chưa (tránh hỏi lại mỗi lần dựng danh sách). */
        boolean detected;
        String translated;
        boolean expanded;
        boolean loading;
        boolean failed;

        boolean canTranslate() {
            return sourceLanguage != null;
        }
    }

    private final long conversationId;
    private final long peerId;
    private final ChatRepository repository = new ChatRepository();
    private final ChatRealtime realtime = ChatRealtime.get();
    private final Handler main = new Handler(Looper.getMainLooper());
    /** Nén ảnh (việc nặng) ở luồng nền, lần lượt từng ảnh. */
    private final ExecutorService imageWorker = Executors.newSingleThreadExecutor();

    private final List<Msg> msgs = new ArrayList<>();
    /** Trạng thái hàng "Dịch" của từng tin, giữ theo khóa tin vì {@link #rebuild()} dựng lại toàn bộ {@link ChatMessage}. */
    private final Map<String, TranslationState> translations = new HashMap<>();
    private final ChatTranslation translator = ChatTranslation.get();
    /** Đã có một lần dựng lại danh sách đang chờ; gộp nhiều callback dịch trong cùng lúc thành một lần. */
    private boolean rebuildQueued;
    private boolean cleared;
    private long localSeq;
    private boolean hasMore;
    private boolean loadingMore;
    private boolean peerTyping;
    private boolean visible;
    private long lastMarkedRead;
    private long lastTypingSentAt;

    private final MutableLiveData<List<ChatMessage>> rows = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(true);
    private final MutableLiveData<String> blockStatus;
    /** NONE, REQUEST_SENT, REQUEST_RECEIVED, FRIENDS; {@code null} khi chưa tải xong (giao diện chưa hiện gì về kết bạn). */
    private final MutableLiveData<String> friendStatus = new MutableLiveData<>();
    private boolean friendBusy;
    /** Người kia đang online với mình không (bạn bè, đang mở app, chưa tắt "Hiện trạng thái online"). Mở màn thì lấy từ server, sau đó theo sự kiện PRESENCE. */
    private final MutableLiveData<Boolean> peerOnline = new MutableLiveData<>(false);
    private final MutableLiveData<Event<String>> toast = new MutableLiveData<>();

    private final Runnable clearTyping = () -> {
        peerTyping = false;
        rebuild();
    };

    private final ChatRealtime.Listener listener = new ChatRealtime.Listener() {
        /** Nối (hoặc nối lại) WebSocket xong: gửi lại các tin còn "đang gửi", lấy bù tin lỡ trong lúc mất mạng, và hỏi lại trạng thái kết bạn. */
        @Override
        public void onConnected() {
            resendPending();
            catchUp(0);
            refreshFriend();
        }

        /** Có sự kiện kết bạn (hoặc cuộc gọi): hỏi lại server trạng thái kết bạn của cuộc trò chuyện này. */
        @Override
        public void onNotificationHint() {
            refreshFriend();
        }

        /** Người kia vừa online hoặc offline: đổi dòng "Online" ở đầu đoạn chat ngay. Sự kiện của người khác bỏ qua. */
        @Override
        public void onPresenceEvent(@NonNull PresenceEvent event) {
            if (event.userId == peerId) {
                peerOnline.setValue(event.online);
            }
        }

        /** Sự kiện ở /user/queue/dm. Kênh này chung cho mọi cuộc trò chuyện của mình nên trước hết lọc đúng cuộc đang mở, rồi xử lý theo loại. */
        @Override
        public void onDmEvent(@NonNull DmEvent event) {
            if (event.conversationId == null || event.conversationId != conversationId) {
                return;
            }
            switch (event.type) {
                case "MESSAGE":      // người kia gửi tin: thêm vào, tắt "đang nhập", và báo đã đọc nếu màn đang hiện
                    if (event.message != null) {
                        setPeerTyping(false);
                        merge(event.message);
                        rebuild();
                        markReadIfNeeded();
                    }
                    break;
                case "ACK":          // server xác nhận tin MÌNH gửi (kèm mã và giờ chính thức): merge() thay bản "đang gửi" bằng bản thật
                case "MESSAGE_EDITED":    // một tin vừa được sửa (của người kia, hoặc của mình sửa từ máy khác; máy vừa sửa cũng nhận, thay lại vô hại)
                case "MESSAGE_DELETED":   // một tin vừa được thu hồi: GIỮ CHỖ tin (thay theo mã), không xóa dòng
                    if (event.message != null) {
                        merge(event.message);
                        rebuild();
                    }
                    break;
                case "READ":         // người kia đã đọc tới tin upToMessageId: đánh dấu "đã xem" cho mọi tin của mình có mã nhỏ hơn hoặc bằng
                    if (event.readerId != null && event.readerId == peerId && event.upToMessageId != null) {
                        for (Msg m : msgs) {
                            if (m.mine && m.id > 0 && m.id <= event.upToMessageId) {
                                m.peerSeen = true;
                            }
                        }
                        rebuild();
                    }
                    break;
                case "TYPING":       // người kia đang nhập: hiện chỉ báo, tự tắt sau TYPING_EXPIRE_MS nếu không có tín hiệu mới (không có sự kiện "ngừng nhập")
                    if (event.typingUserId != null && event.typingUserId == peerId) {
                        setPeerTyping(true);
                        main.removeCallbacks(clearTyping);
                        main.postDelayed(clearTyping, TYPING_EXPIRE_MS);
                    }
                    break;
                default:
                    break;
            }
        }

        /**
         * Lỗi khi gửi tin (kênh /user/queue/errors, chung mọi cuộc trò chuyện). details.clientMsgId cho biết TIN NÀO lỗi để đánh dấu "gửi lỗi" (chạm để gửi lại);
         * BLOCKED thì chuyển sang trạng thái bị chặn (ẩn ô nhập), lỗi khác thì báo bằng toast.
         */
        @Override
        public void onSendError(@NonNull WsError error) {
            String cid = error.details == null ? null : error.details.get("clientMsgId");
            String conv = error.details == null ? null : error.details.get("conversationId");
            if (conv != null && !conv.equals(String.valueOf(conversationId))) {
                return;     // lỗi của cuộc trò chuyện khác
            }
            if (cid != null) {
                for (Msg m : msgs) {
                    if (cid.equals(m.clientMsgId) && m.id == 0) {
                        failPending(m);
                    }
                }
            }
            if ("BLOCKED".equals(error.code)) {
                blockStatus.setValue("BLOCKED_ME");
            } else if (error.message != null) {
                toast.setValue(new Event<>(error.message));
            }
        }
    };

    public ChatViewModel(@NonNull Application application, long conversationId, long peerId, @NonNull String initialBlockStatus) {
        super(application);
        this.conversationId = conversationId;
        this.peerId = peerId;
        this.blockStatus = new MutableLiveData<>(initialBlockStatus);
        realtime.addListener(listener);
        loadLatest();
        refreshFriend();
    }

    // ------------------------------------------------------------------ cho giao diện

    /** Các dòng để hiện (đã chen nhãn ngày và dòng "đang nhập"), cũ nhất trước. */
    public LiveData<List<ChatMessage>> getRows() {
        return rows;
    }

    public LiveData<Boolean> getLoading() {
        return loading;
    }

    /** NONE, BLOCKED_BY_ME (mình đã chặn) hoặc BLOCKED_ME (người kia đã chặn mình). */
    public LiveData<String> getBlockStatus() {
        return blockStatus;
    }

    public LiveData<String> getFriendStatus() {
        return friendStatus;
    }

    /** true khi người kia đang online với mình (hiện dòng "Online" và chấm xanh ở đầu đoạn chat). */
    public LiveData<Boolean> getPeerOnline() {
        return peerOnline;
    }

    public LiveData<Event<String>> getToast() {
        return toast;
    }

    /**
     * Chạm hàng "Dịch" của một tin: đã có bản dịch thì mở/ẩn, chưa có thì dịch sang tiếng Việt.
     * Lần đầu dịch một ngôn ngữ, ML Kit tải bộ dịch về nên hàng hiện "Đang dịch…" trong giây lát.
     */
    public void onTranslate(@NonNull ChatMessage message) {
        if (message.key == null) {
            return;
        }
        TranslationState state = translations.get(message.key);
        if (state == null || !state.canTranslate() || state.loading) {
            return;
        }
        if (state.translated != null) {
            state.expanded = !state.expanded;
            rebuild();
            return;
        }
        String text = state.text;
        if (text == null) {
            return;
        }
        state.expanded = true;
        state.failed = false;
        state.loading = true;
        rebuild();

        translator.translate(text, result -> {
            TranslationState current = translations.get(message.key);
            if (current == null || !text.equals(current.text)) {
                return;     // tin đã bị sửa trong lúc dịch: bỏ kết quả cũ
            }
            current.loading = false;
            if (result == null) {
                current.failed = true;
                current.expanded = false;
            } else {
                current.translated = result;
                current.expanded = true;
            }
            postRebuild();
        });
    }

    /** Màn chat đang hiện: tin của người kia đến lúc này được coi là đã đọc. */
    public void setVisible(boolean visible) {
        this.visible = visible;
        if (visible) {
            markReadIfNeeded();
        }
    }

    public boolean hasMoreOlder() {
        return hasMore && !loadingMore;
    }

    // ------------------------------------------------------------------ gửi

    /**
     * Gửi một tin chữ: hiện ngay với trạng thái "đang gửi" (id = 0, chưa có mã server) rồi mới gửi đi, để người dùng thấy tin xuất hiện tức thì dù mạng chậm.
     * Không gửi khi trống hoặc đang chặn nhau. localSeq giữ đúng thứ tự gửi giữa các tin chưa có mã.
     */
    public void send(@NonNull String rawText) {
        sendContent(rawText.trim());
    }

    /** Gửi một thẻ lịch hẹn (mã hóa trong nội dung tin, xem {@link ChatAppointment}). */
    public void sendAppointment(long atMillis) {
        sendContent(ChatAppointment.encode(atMillis));
    }

    /** Gửi tin báo đã hủy lịch hẹn. */
    public void sendAppointmentCancelled(long atMillis) {
        sendContent(ChatAppointment.encodeCancelled(atMillis));
    }

    /**
     * Gửi nội dung đã chuẩn bị: hiện ngay với trạng thái "đang gửi" (id = 0, chưa có mã server) rồi mới gửi đi, để người dùng thấy tin xuất hiện tức thì dù mạng chậm.
     * Không gửi khi trống hoặc đang chặn nhau. localSeq giữ đúng thứ tự gửi giữa các tin chưa có mã.
     */
    private void sendContent(@NonNull String text) {
        if (text.isEmpty() || !"NONE".equals(blockStatus.getValue())) {
            return;
        }
        Msg m = new Msg();
        m.clientMsgId = UUID.randomUUID().toString();
        m.mine = true;
        m.content = text;
        m.createdAt = Instant.now();
        m.status = ChatMessage.Status.SENDING;
        m.localSeq = ++localSeq;
        msgs.add(m);
        rebuild();
        transmit(m);
    }

    /** Gửi lại một tin bị lỗi (đúng {@code clientMsgId} cũ, nên server không tạo tin thứ hai). Tin ảnh được nén và tải lên lại từ ảnh đã chọn. */
    public void retry(@NonNull String clientMsgId) {
        for (Msg m : msgs) {
            if (clientMsgId.equals(m.clientMsgId) && m.id == 0 && m.status == ChatMessage.Status.FAILED) {
                m.status = ChatMessage.Status.SENDING;
                rebuild();
                if (m.image) {
                    uploadImage(m);
                } else {
                    transmit(m);
                }
            }
        }
    }

    // ------------------------------------------------------------------ gửi ảnh, sửa, thu hồi (docs/android-guide.md mục 6.4b)

    /**
     * Gửi một tin ảnh: hiện ngay bằng chính ảnh vừa chọn với trạng thái "đang gửi" (giống tin chữ), rồi nén (ở luồng nền) và tải lên bằng REST với {@code clientMsgId}
     * của tin. Server trả tin thật (có {@code imageUrl}) thì thay bản đang chờ. Lỗi (mạng, ảnh hỏng, quá 10 ảnh mỗi 10 phút...) thì tin chuyển "gửi lỗi, chạm để gửi lại"
     * và báo lý do bằng toast. Không gửi khi đang chặn nhau.
     */
    public void sendImage(@NonNull Uri uri) {
        if (!"NONE".equals(blockStatus.getValue())) {
            return;
        }
        Msg m = new Msg();
        m.clientMsgId = UUID.randomUUID().toString();
        m.mine = true;
        m.content = "";
        m.image = true;
        m.localImage = uri;
        m.createdAt = Instant.now();
        m.status = ChatMessage.Status.SENDING;
        m.localSeq = ++localSeq;
        msgs.add(m);
        rebuild();
        uploadImage(m);
    }

    /** Nén ảnh ở luồng nền rồi tải lên. Gọi cả khi gửi lần đầu và khi gửi lại (cùng clientMsgId). */
    private void uploadImage(Msg m) {
        imageWorker.execute(() -> {
            byte[] jpeg;
            try {
                jpeg = ImageCompressor.toAvatarJpeg(getApplication().getContentResolver(), m.localImage);
            } catch (IOException e) {
                main.post(() -> failImage(m, e.getMessage()));
                return;
            }
            repository.sendImage(conversationId, m.clientMsgId, jpeg, new AuthRepository.Callback<Message>() {
                @Override
                public void onSuccess(Message server) {
                    merge(server);      // thay bản đang chờ (cùng clientMsgId); nếu ACK đến trước thì tin đã thật, merge theo mã là vô hại
                    rebuild();
                }

                @Override
                public void onError(String message) {
                    failImage(m, message);
                }
            });
        });
    }

    private void failImage(Msg m, String reason) {
        if (m.id == 0 && m.status == ChatMessage.Status.SENDING) {
            m.status = ChatMessage.Status.FAILED;
            rebuild();
        }
        if (reason != null) {
            toast.setValue(new Event<>(reason));
        }
    }

    /**
     * Sửa tin chữ của mình (chỉ tin đã có mã, trong 15 phút: xem {@link MessageRules}). Thành công thì thay tin bằng bản server trả; cả hai người và mọi máy cũng nhận
     * MESSAGE_EDITED. Lỗi (quá 15 phút, tin đã thu hồi, đang chặn nhau...) thì báo bằng toast và giữ nguyên tin.
     */
    public void editMessage(long messageId, @NonNull String newText) {
        String text = newText.trim();
        if (text.isEmpty() || messageId <= 0) {
            return;
        }
        repository.editMessage(conversationId, messageId, text, new AuthRepository.Callback<Message>() {
            @Override
            public void onSuccess(Message server) {
                merge(server);
                rebuild();
            }

            @Override
            public void onError(String message) {
                toast.setValue(new Event<>(message));
            }
        });
    }

    /**
     * Thu hồi tin của mình (chữ hoặc ảnh, bất kỳ lúc nào). Thành công thì tin GIỮ NGUYÊN CHỖ nhưng hiện "Tin nhắn đã được thu hồi" (ảnh và nội dung bị xóa thật trên server);
     * người kia và các máy khác nhận MESSAGE_DELETED. Server không xóa được ảnh (502) thì tin giữ nguyên và báo để thử lại.
     */
    public void deleteMessage(long messageId) {
        if (messageId <= 0) {
            return;
        }
        repository.deleteMessage(conversationId, messageId, new AuthRepository.Callback<Message>() {
            @Override
            public void onSuccess(Message server) {
                merge(server);
                rebuild();
            }

            @Override
            public void onError(String message) {
                toast.setValue(new Event<>(message));
            }
        });
    }

    /** Người dùng đang gõ: báo cho người kia (tối đa mỗi 3 giây một lần). */
    public void onUserTyping() {
        long now = System.currentTimeMillis();
        if (now - lastTypingSentAt >= TYPING_SEND_INTERVAL_MS && "NONE".equals(blockStatus.getValue())) {
            lastTypingSentAt = now;
            realtime.sendTyping(conversationId);
        }
    }

    private void transmit(Msg m) {
        realtime.sendMessage(conversationId, m.clientMsgId, m.content);   // chưa nối thì trả false: giữ "đang gửi", gửi lại lúc nối
        main.postDelayed(() -> {
            if (m.id == 0 && m.status == ChatMessage.Status.SENDING) {
                failPending(m);
            }
        }, SEND_TIMEOUT_MS);
    }

    private void resendPending() {
        for (Msg m : new ArrayList<>(msgs)) {
            // Tin ảnh gửi bằng REST (đang tải lên hoặc đã lỗi và chờ bấm gửi lại), không gửi lại qua WebSocket
            if (m.id == 0 && m.status == ChatMessage.Status.SENDING && !m.image) {
                realtime.sendMessage(conversationId, m.clientMsgId, m.content);
            }
        }
    }

    private void failPending(Msg m) {
        if (m.id == 0 && m.status == ChatMessage.Status.SENDING) {
            m.status = ChatMessage.Status.FAILED;
            rebuild();
        }
    }

    // ------------------------------------------------------------------ tải

    /** Tải trang tin mới nhất khi mở đoạn chat (và khi lấy bù mà chưa có tin nào). Xong thì tắt vòng tải và báo đã đọc nếu màn đang hiện. */
    private void loadLatest() {
        repository.latestMessages(conversationId, PAGE, new AuthRepository.Callback<MessagePage>() {
            @Override
            public void onSuccess(MessagePage page) {
                loading.setValue(false);
                hasMore = page.hasMore;
                mergeAll(page.messages);
                rebuild();
                markReadIfNeeded();
            }

            @Override
            public void onError(String message) {
                loading.setValue(false);
                toast.setValue(new Event<>(message));
            }
        });
    }

    /** Cuộn lên đầu: tải trang cũ hơn. */
    public void loadOlder() {
        long oldest = oldestServerId();
        if (!hasMore || loadingMore || oldest == 0) {
            return;
        }
        loadingMore = true;
        repository.messagesBefore(conversationId, oldest, PAGE, new AuthRepository.Callback<MessagePage>() {
            @Override
            public void onSuccess(MessagePage page) {
                loadingMore = false;
                hasMore = page.hasMore;
                mergeAll(page.messages);
                rebuild();
            }

            @Override
            public void onError(String message) {
                loadingMore = false;
                toast.setValue(new Event<>(message));
            }
        });
    }

    /** Lấy bù tin đã lỡ sau mốc tin lớn nhất đang có; còn nữa thì lấy tiếp (tối đa vài lượt). */
    private void catchUp(int round) {
        long last = newestServerId();
        if (last == 0 || round >= 5) {
            if (last == 0) {
                loadLatest();
            }
            return;
        }
        repository.messagesAfter(conversationId, last, 100, new AuthRepository.Callback<MessagePage>() {
            @Override
            public void onSuccess(MessagePage page) {
                mergeAll(page.messages);
                rebuild();
                markReadIfNeeded();
                if (page.hasMore) {
                    catchUp(round + 1);
                }
            }

            @Override
            public void onError(String message) {
                // mạng chập chờn: lần nối lại kế tiếp sẽ lấy bù tiếp
            }
        });
    }

    // ------------------------------------------------------------------ đã đọc

    private void markReadIfNeeded() {
        if (!visible) {
            return;
        }
        long lastIncoming = 0;
        for (Msg m : msgs) {
            if (!m.mine && m.id > lastIncoming) {
                lastIncoming = m.id;
            }
        }
        if (lastIncoming <= lastMarkedRead) {
            return;
        }
        long upTo = lastIncoming;
        long previous = lastMarkedRead;
        lastMarkedRead = upTo;
        repository.markRead(conversationId, upTo, new AuthRepository.Callback<MarkReadResponse>() {
            @Override
            public void onSuccess(MarkReadResponse data) {
            }

            @Override
            public void onError(String message) {
                lastMarkedRead = previous;      // thử lại ở lần sau
            }
        });
    }

    // ------------------------------------------------------------------ kết bạn

    /** Tải lại trạng thái kết bạn từ danh sách cuộc trò chuyện (lỗi thì giữ nguyên trạng thái cũ, không báo). */
    public void refreshFriend() {
        repository.conversation(conversationId, new AuthRepository.Callback<com.example.pairup.network.ApiModels.Conversation>() {
            @Override
            public void onSuccess(com.example.pairup.network.ApiModels.Conversation c) {
                applyFriend(c);
            }

            @Override
            public void onError(String message) {
            }
        });
    }

    public void sendFriendRequest() {
        answerFriend(0);
    }

    public void acceptFriend() {
        answerFriend(1);
    }

    public void declineFriend() {
        answerFriend(2);
    }

    /** 0 = gửi lời mời, 1 = chấp nhận, 2 = từ chối. Đang chờ kết quả một lần bấm thì bỏ qua lần bấm tiếp. */
    private void answerFriend(int action) {
        if (friendBusy) {
            return;
        }
        friendBusy = true;
        AuthRepository.Callback<com.example.pairup.network.ApiModels.Conversation> done = new AuthRepository.Callback<com.example.pairup.network.ApiModels.Conversation>() {
            @Override
            public void onSuccess(com.example.pairup.network.ApiModels.Conversation c) {
                friendBusy = false;
                applyFriend(c);
                com.example.pairup.push.PushNotifier.cancelFriend(getApplication(), conversationId);   // lời mời đã xử lý: gỡ thông báo trên thanh trạng thái
            }

            @Override
            public void onError(String message) {
                friendBusy = false;
                toast.setValue(new Event<>(message));
                refreshFriend();     // ví dụ lời mời đã không còn: lấy lại trạng thái đúng
            }
        };
        if (action == 0) {
            repository.sendFriendRequest(conversationId, done);
        } else if (action == 1) {
            repository.acceptFriend(conversationId, done);
        } else {
            repository.declineFriend(conversationId, done);
        }
    }

    /** Hủy bạn (nút "Hủy bạn" trong menu chat). Thành công thì thanh kết bạn tự đổi về "Kết bạn". */
    public void unfriend(AuthRepository.Callback<Void> callback) {
        repository.unfriend(conversationId, new AuthRepository.Callback<com.example.pairup.network.ApiModels.Conversation>() {
            @Override
            public void onSuccess(com.example.pairup.network.ApiModels.Conversation c) {
                applyFriend(c);
                callback.onSuccess(null);
            }

            @Override
            public void onError(String message) {
                callback.onError(message);
            }
        });
    }

    private void applyFriend(com.example.pairup.network.ApiModels.Conversation c) {
        friendStatus.setValue(c.friendStatus == null ? "NONE" : c.friendStatus);
        peerOnline.setValue(c.peerOnline);
    }

    // ------------------------------------------------------------------ chặn

    /** Chặn người kia. Thành công thì ẩn ô nhập ngay (server vẫn là nguồn sự thật). Chặn giữa lúc đang gọi thì server tự kết thúc cuộc gọi đó. */
    public void block() {
        repository.block(conversationId, new AuthRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void data) {
                blockStatus.setValue("BLOCKED_BY_ME");
            }

            @Override
            public void onError(String message) {
                toast.setValue(new Event<>(message));
            }
        });
    }

    /** Bỏ chặn: trả về NONE để hiện lại ô nhập. */
    public void unblock() {
        repository.unblock(conversationId, new AuthRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void data) {
                blockStatus.setValue("NONE");
            }

            @Override
            public void onError(String message) {
                toast.setValue(new Event<>(message));
            }
        });
    }

    // ------------------------------------------------------------------ gộp dữ liệu

    private void mergeAll(List<Message> list) {
        if (list != null) {
            for (Message m : list) {
                merge(m);
            }
        }
    }

    /** Gộp một tin của server vào bộ nhớ: loại trùng theo mã tin, và tin mình gửi thì thay bản "đang chờ" có cùng clientMsgId. */
    private void merge(Message server) {
        Msg existing = null;
        for (Msg m : msgs) {
            if (m.id == server.id) {
                existing = m;
                break;
            }
        }
        if (existing == null && server.clientMsgId != null) {
            for (Msg m : msgs) {
                if (m.id == 0 && server.clientMsgId.equals(m.clientMsgId)) {
                    existing = m;
                    break;
                }
            }
        }
        if (existing == null) {
            existing = new Msg();
            msgs.add(existing);
        }
        existing.id = server.id;
        existing.clientMsgId = server.clientMsgId;
        existing.mine = server.senderId != peerId;
        existing.content = server.content == null ? "" : server.content;
        existing.image = "IMAGE".equals(server.type);
        existing.imageUrl = server.imageUrl;
        if (server.imageUrl != null || server.deleted) {
            existing.localImage = null;     // đã có ảnh thật trên server (hoặc tin đã thu hồi): bỏ ảnh tạm trên máy
        }
        existing.edited = server.editedAt != null;
        existing.deleted = server.deleted;
        existing.createdAt = ChatTimes.parse(server.createdAt) != null ? ChatTimes.parse(server.createdAt) : Instant.now();
        existing.peerSeen = existing.mine && server.readAt != null;
        existing.status = ChatMessage.Status.NONE;
    }

    private long oldestServerId() {
        long oldest = 0;
        for (Msg m : msgs) {
            if (m.id > 0 && (oldest == 0 || m.id < oldest)) {
                oldest = m.id;
            }
        }
        return oldest;
    }

    private long newestServerId() {
        long newest = 0;
        for (Msg m : msgs) {
            newest = Math.max(newest, m.id);
        }
        return newest;
    }

    private void setPeerTyping(boolean typing) {
        if (peerTyping != typing) {
            peerTyping = typing;
            rebuild();
        }
    }

    // ------------------------------------------------------------------ dựng các dòng hiển thị

    private void rebuild() {
        // tin đã có mã sắp theo mã; tin đang chờ xếp sau cùng theo thứ tự gửi
        msgs.sort(Comparator.<Msg>comparingInt(m -> m.id > 0 ? 0 : 1).thenComparingLong(m -> m.id > 0 ? m.id : m.localSeq));
        // loại trùng mã (an toàn nếu ACK và lấy bù cùng thêm một tin)
        Iterator<Msg> it = msgs.iterator();
        long prev = -1;
        while (it.hasNext()) {
            Msg m = it.next();
            if (m.id > 0 && m.id == prev) {
                it.remove();
            }
            prev = m.id > 0 ? m.id : -1;
        }

        Msg lastSeenMine = null;
        for (Msg m : msgs) {
            if (m.mine && m.id > 0 && m.peerSeen) {
                lastSeenMine = m;
            }
        }

        Application app = getApplication();
        // Mốc giờ đã có tin hủy: thẻ đặt lịch cũ của mốc đó được thay bằng thẻ "Đã hủy lịch".
        Set<Long> cancelledTimes = new HashSet<>();
        for (Msg m : msgs) {
            ChatAppointment.Appointment appointment = ChatAppointment.parse(m.content);
            if (appointment != null && appointment.cancelled) {
                cancelledTimes.add(appointment.atMillis);
            }
        }

        List<ChatMessage> out = new ArrayList<>();
        LocalDate day = null;
        for (Msg m : msgs) {
            // Tin ảnh và tin đã thu hồi không có nội dung chữ nên không bao giờ là thẻ lịch hẹn
            ChatAppointment.Appointment appointment = m.image || m.deleted ? null : ChatAppointment.parse(m.content);
            if (appointment != null && !appointment.cancelled && cancelledTimes.contains(appointment.atMillis)) {
                continue;       // lịch này đã bị hủy: chỉ hiện thẻ hủy
            }
            LocalDate d = ChatTimes.dayOf(m.createdAt);
            if (!d.equals(day)) {
                day = d;
                out.add(ChatMessage.date(ChatTimes.dayLabel(app, d)));
            }
            ChatMessage.Status status = m.status;
            if (m.mine && status == ChatMessage.Status.NONE && m == lastSeenMine) {
                status = ChatMessage.Status.SEEN;
            }
            if (appointment != null) {
                out.add(ChatMessage.appointment(
                        m.mine ? "c" + m.clientMsgId : "m" + m.id,
                        m.mine ? m.clientMsgId : "",
                        status,
                        m.mine,
                        appointment.atMillis,
                        appointment.cancelled));
            } else {
                String key = m.mine ? "c" + m.clientMsgId : "m" + m.id;
                TranslationState translation = translationState(key, m);
                out.add(ChatMessage.real(m.mine, key, m.content, m.mine ? m.clientMsgId : null, status,
                        m.id, m.createdAt.toEpochMilli(), m.image, m.imageUrl, m.localImage == null ? null : m.localImage.toString(),
                        m.edited, m.deleted, translation.canTranslate(), translation.translated,
                        translation.expanded, translation.loading, translation.failed));
            }
        }
        if (peerTyping) {
            out.add(ChatMessage.typing(app.getString(R.string.chat_thread_typing) + "..."));
        }
        rows.setValue(out);
    }

    /**
     * Trạng thái hàng "Dịch" của một tin, tạo mới nếu chưa có. Lần đầu thấy nội dung này thì hỏi Language Identification
     * xem có phải tiếng Việt không; kết quả về thì dựng lại danh sách để hàng "Dịch" xuất hiện.
     * Tin ảnh, tin đã thu hồi và tin rỗng không có gì để dịch.
     */
    @NonNull
    private TranslationState translationState(@NonNull String key, @NonNull Msg message) {
        TranslationState state = translations.get(key);
        if (state == null) {
            state = new TranslationState();
            translations.put(key, state);
        }

        boolean hasText = !message.image && !message.deleted
                && message.content != null && !message.content.trim().isEmpty();
        if (!hasText) {
            state.text = null;
            state.sourceLanguage = null;
            state.detected = true;
            state.translated = null;
            state.expanded = false;
            state.loading = false;
            state.failed = false;
            return state;
        }

        if (!message.content.equals(state.text)) {
            // Tin mới, hoặc tin vừa được sửa: bản dịch cũ không còn đúng nên nhận diện và dịch lại từ đầu.
            state.text = message.content;
            state.sourceLanguage = null;
            state.detected = false;
            state.translated = null;
            state.expanded = false;
            state.loading = false;
            state.failed = false;
        }

        if (!state.detected) {
            state.detected = true;
            String text = message.content;
            translator.sourceLanguage(text, source -> {
                TranslationState current = translations.get(key);
                if (current != null && text.equals(current.text)) {
                    current.sourceLanguage = source;
                    postRebuild();
                }
            });
        }
        return state;
    }

    /** Dựng lại danh sách sau khi có kết quả dịch; gộp nhiều callback đến cùng lúc thành một lần dựng. */
    private void postRebuild() {
        if (cleared || rebuildQueued) {
            return;
        }
        rebuildQueued = true;
        main.post(() -> {
            rebuildQueued = false;
            rebuild();
        });
    }

    @Override
    protected void onCleared() {
        cleared = true;
        realtime.removeListener(listener);
        main.removeCallbacksAndMessages(null);
        imageWorker.shutdown();
    }

    /** Tạo ViewModel kèm tham số của cuộc trò chuyện. */
    public static final class Factory implements ViewModelProvider.Factory {
        private final Application app;
        private final long conversationId;
        private final long peerId;
        private final String blockStatus;

        public Factory(@NonNull Application app, long conversationId, long peerId, @NonNull String blockStatus) {
            this.app = app;
            this.conversationId = conversationId;
            this.peerId = peerId;
            this.blockStatus = blockStatus;
        }

        @NonNull
        @Override
        @SuppressWarnings("unchecked")
        public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
            return (T) new ChatViewModel(app, conversationId, peerId, blockStatus);
        }
    }
}

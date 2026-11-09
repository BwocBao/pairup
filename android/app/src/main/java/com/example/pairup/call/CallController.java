package com.example.pairup.call;

import android.app.Application;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.pairup.R;
import com.example.pairup.core.Event;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.data.CallRepository;
import com.example.pairup.data.ChatRealtime;
import com.example.pairup.network.ApiModels.CallEvent;
import com.example.pairup.network.ApiModels.CallInfo;
import com.example.pairup.network.ApiModels.RtcCredentials;
import com.example.pairup.push.PushNotifier;

/**
 * Điều khiển MỘT cuộc gọi video cho cả ứng dụng (không gắn với màn hình nào), nên cuộc gọi vẫn sống khi người dùng sang màn khác.
 *
 * <p>Gom ba nguồn: người dùng (bấm gọi, nhận, từ chối, gác máy, bật/tắt mic và camera), server (sự kiện WebSocket, kết quả API, và hỏi lại khi lỡ sự kiện),
 * và Agora SDK ({@link AgoraCall}: người kia vào/rời phòng, token sắp hết hạn). Trạng thái nằm trong {@link CallState}; quy tắc chuyển giai đoạn khi nhận
 * sự kiện nằm ở {@link CallSignals} (thuần, có test). Lớp này chỉ lo việc phụ khi giai đoạn đổi: đổ chuông, vào hoặc rời phòng, dịch vụ nền, dọn thông báo.</p>
 *
 * <p>BẢN ĐỒ CÁC LUỒNG (đi từ đâu tới hàm nào):</p>
 * <ol>
 *   <li><b>Mình gọi đi</b>: nút gọi ở {@code ChatFragment} (hoặc "Mời luyện lại" ở màn Thông báo) -> {@code MainActivity#withCallPermissions} (xin camera, micro)
 *       -> {@link #start} (OUTGOING ngay, gọi {@code POST /api/conversations/{id}/call}) -> {@link #onStartResult}. Người kia nhận thì server đẩy sự kiện
 *       ACCEPTED kèm token ({@link #onCallEvent} -> {@link CallSignals#apply}) -> CONNECTED -> {@link #joinRoom}.</li>
 *   <li><b>Có người gọi, app đang mở</b>: server đẩy INVITE qua WebSocket -> {@link ChatRealtime} -> {@link #onCallEvent} -> {@link CallSignals#apply} (INCOMING)
 *       -> {@link #afterPhaseChange} đổ chuông; {@code MainActivity#observeCall} tự mở màn gọi. Bấm Trả lời -> {@link #accept} (API trả luôn token).</li>
 *   <li><b>Có người gọi, app tắt hoặc ở nền</b>: server đẩy FCM CALL_INVITE -> {@code PairUpMessagingService} (kiểm tra còn đổ chuông thật) -> {@code PushNotifier}
 *       dựng thông báo cuộc gọi (chuông lặp, full-screen intent trên màn hình khóa) -> người dùng chạm -> {@code MainActivity} đọc extra {@code EXTRA_OPEN_CALL}
 *       -> {@link #openIncoming} (hỏi server rồi mới hiện màn trả lời). Người gọi hủy hoặc hết hạn thì FCM CALL_CANCEL gỡ thông báo.</li>
 *   <li><b>Kết thúc</b>: bấm nút đỏ -> {@link #declineOrEnd} / {@link #hangUp} (API {@code reject} / {@code end}); hoặc nhận sự kiện REJECTED, CANCELLED, EXPIRED, ENDED
 *       từ server. Cả hai đường đều qua {@link #afterPhaseChange}: tắt chuông, rời phòng, tắt dịch vụ nền, gỡ thông báo.</li>
 *   <li><b>Lỡ sự kiện</b> (mất mạng, máy ngủ): {@link #resync} hỏi lại {@code GET /api/calls/{id}} khi nối lại WebSocket hoặc quá hạn đổ chuông 2 giây
 *       mà không thấy sự kiện nào.</li>
 *   <li><b>Token Agora hết hạn</b> (khoảng 1 giờ): SDK báo {@code onTokenWillExpire} -> {@link #renewToken} xin token mới bằng cùng API {@code GET /api/calls/{id}}.</li>
 * </ol>
 *
 * <p>Mọi hàm gọi trên MAIN thread. Quyền camera và micro phải xin TRƯỚC khi gọi {@link #start} hoặc {@link #accept} (xem {@code MainActivity#withCallPermissions}).</p>
 *
 * <p>Chống lỗi do sự kiện đến sai thứ tự: khi mình bấm nhận/từ chối/hủy thì cuộc gọi chuyển sang trạng thái mới NGAY (lạc quan), nên các sự kiện server
 * gửi lại cho chính mình (ACCEPTED, REJECTED, CANCELLED...) rơi vào cuộc đã kết thúc và vô hại; riêng ACCEPTED của chính mình khi đang chờ kết quả nhận được bỏ qua bằng cờ {@code accepting}.</p>
 */
public final class CallController implements ChatRealtime.Listener {

    private static final String TAG = "CallController";
    private static final long DEFAULT_RING_MS = 60_000L;
    /** Quá hạn đổ chuông mà chưa thấy sự kiện nào thì chờ thêm chừng này rồi hỏi lại server cho chắc. */
    private static final long RESYNC_SLACK_MS = 2_000L;
    /** Người kia rời phòng quá chừng này mà không vào lại thì coi như máy sập: gác máy hộ (server không biết vì tiếng đi thẳng giữa hai máy). */
    private static final long PEER_GONE_GRACE_MS = 15_000L;

    private static final AuthRepository.Callback<CallInfo> IGNORE = new AuthRepository.Callback<CallInfo>() {
        @Override
        public void onSuccess(CallInfo data) {
        }

        @Override
        public void onError(String message) {
        }
    };

    private static volatile CallController instance;

    /** Gọi một lần ở {@code Application.onCreate}, SAU {@code ApiClient.init} và {@code ChatRealtime.init}. */
    public static void init(@NonNull Application app) {
        if (instance == null) {
            synchronized (CallController.class) {
                if (instance == null) {
                    instance = new CallController(app);
                    ChatRealtime.get().addListener(instance);
                }
            }
        }
    }

    @NonNull
    public static CallController get() {
        CallController current = instance;
        if (current == null) {
            throw new IllegalStateException("CallController chưa được init trong PairUpApp");
        }
        return current;
    }

    /** Đã đăng xuất: bỏ cuộc gọi đang có (không gọi server vì đã mất phiên). Chưa init thì bỏ qua. */
    public static void onLoggedOut() {
        CallController current = instance;
        if (current != null) {
            current.reset();
        }
    }

    private final Application app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final CallRepository repository = new CallRepository();
    private final CallState state = new CallState();
    private final MutableLiveData<CallState> live = new MutableLiveData<>(new CallState());
    private final MutableLiveData<Event<String>> messages = new MutableLiveData<>();

    @Nullable
    private AgoraCall room;
    @Nullable
    private Ringtone ringtone;
    /** Đang chờ server trả lời yêu cầu nhận cuộc gọi. */
    private boolean accepting;
    /** Mình bấm hủy trước khi server kịp trả mã cuộc gọi: khi có mã thì kết thúc luôn cuộc vừa tạo. */
    private boolean cancelWhenIdKnown;
    /** Số thứ tự lần bấm gọi, để kết quả của lần cũ không đè lên cuộc mới. */
    private int startSeq;
    /** Theo dõi mic, camera đã báo server và lời gọi đang bay. Xem {@link #syncMedia}. */
    private final CallMediaSync mediaSync = new CallMediaSync();

    private final Runnable resync = this::resync;
    private final Runnable peerGone = this::hangUp;

    private CallController(Application app) {
        this.app = app;
    }

    /** Trạng thái cuộc gọi cho giao diện (luôn có giá trị; {@code IDLE} khi không có gì). */
    @NonNull
    public LiveData<CallState> state() {
        return live;
    }

    /** Lời báo một lần cho người dùng khi không có màn gọi để hiện (ví dụ cuộc gọi đã kết thúc khi mở từ thông báo). */
    @NonNull
    public LiveData<Event<String>> messages() {
        return messages;
    }

    public boolean isActive() {
        return state.isActive();
    }

    // ------------------------------------------------------------------ người dùng

    /** Bấm gọi người trong cuộc trò chuyện {@code conversationId}. Bỏ qua nếu đang có cuộc gọi khác. */
    public void start(long conversationId, long peerId, @NonNull String peerName, @Nullable String peerAvatar) {
        if (!state.isFree()) {
            return;
        }
        int seq = ++startSeq;
        cancelWhenIdKnown = false;
        change(() -> state.begin(CallState.Phase.OUTGOING, "", conversationId, peerId, peerName, peerAvatar, System.currentTimeMillis() + DEFAULT_RING_MS));

        repository.start(conversationId, new AuthRepository.Callback<CallInfo>() {
            @Override
            public void onSuccess(CallInfo info) {
                if (seq != startSeq) {
                    return;
                }
                if (cancelWhenIdKnown) {
                    // mình đã hủy trong lúc chờ: kết thúc cuộc vừa tạo để người kia không đổ chuông (hoặc không bị kéo vào phòng)
                    cancelWhenIdKnown = false;
                    if (info.callId != null) {
                        repository.end(info.callId, IGNORE);
                    }
                    return;
                }
                if (state.phase != CallState.Phase.OUTGOING) {
                    return;
                }
                onStartResult(info);
            }

            @Override
            public void onError(String message) {
                if (seq == startSeq && state.phase == CallState.Phase.OUTGOING) {
                    change(() -> state.end(CallState.EndReason.ERROR, message));
                }
            }
        });
    }

    /** Mở cuộc gọi đến từ thông báo đẩy: hỏi server cuộc gọi còn đổ chuông không rồi mới hiện màn trả lời. */
    public void openIncoming(@NonNull String callId) {
        if (callId.isEmpty() || (state.isActive() && callId.equals(state.callId))) {
            return;
        }
        if (!state.isFree()) {
            return;
        }
        repository.get(callId, new AuthRepository.Callback<CallInfo>() {
            @Override
            public void onSuccess(CallInfo info) {
                // thông báo đẩy có thể tới muộn: chỉ hiện màn trả lời nếu cuộc gọi VẪN đang đổ chuông và mình là người được gọi
                if (!"RINGING".equals(info.status) || !"CALLEE".equals(info.role)) {
                    messages.setValue(new Event<>(app.getString(R.string.call_already_over)));
                    return;
                }
                if (state.isFree()) {
                    change(() -> state.begin(CallState.Phase.INCOMING, info.callId, info.conversationId,
                            info.peer == null ? 0 : info.peer.id, info.peer == null || info.peer.displayName == null ? "" : info.peer.displayName,
                            info.peer == null ? null : info.peer.avatarUrl, CallSignals.parseMillis(info.expiresAt)));
                }
            }

            @Override
            public void onError(String message) {
                messages.setValue(new Event<>(app.getString(R.string.call_already_over)));
            }
        });
    }

    /** Trả lời cuộc gọi đang đổ chuông. */
    public void accept() {
        if (state.phase != CallState.Phase.INCOMING || accepting) {
            return;
        }
        accepting = true;
        String callId = state.callId;
        repository.accept(callId, new AuthRepository.Callback<CallInfo>() {
            @Override
            public void onSuccess(CallInfo info) {
                accepting = false;
                // trong lúc chờ server, cuộc gọi có thể đã đổi (người gọi hủy, hết hạn) hoặc mình đã sang cuộc khác: bỏ kết quả này
                if (state.phase != CallState.Phase.INCOMING || !callId.equals(state.callId)) {
                    return;
                }
                // server nhận mà không trả thông tin vào phòng: coi như lỡ cuộc gọi
                if (info.agora == null) {
                    change(() -> state.end(CallState.EndReason.MISSED, null));
                    return;
                }
                long accepted = CallSignals.parseMillis(info.acceptedAt);
                change(() -> {
                    state.credentials = info.agora;
                    state.acceptedAtMillis = accepted > 0 ? accepted : System.currentTimeMillis();
                    state.phase = CallState.Phase.CONNECTED;
                });
            }

            @Override
            public void onError(String code, String message) {
                accepting = false;
                if (state.phase != CallState.Phase.INCOMING || !callId.equals(state.callId)) {
                    return;
                }
                // 409 CALL_EXPIRED / CALL_NOT_RINGING: người gọi hủy hoặc hết giờ ngay lúc mình bấm: không dọa người dùng bằng lỗi
                boolean tooLate = "CALL_EXPIRED".equals(code) || "CALL_NOT_RINGING".equals(code);
                change(() -> state.end(tooLate ? CallState.EndReason.MISSED : CallState.EndReason.ERROR, tooLate ? null : message));
            }

            @Override
            public void onError(String message) {
                onError("", message);
            }
        });
    }

    /** Nút đỏ ở mọi giai đoạn: từ chối (đang có người gọi), hủy lời mời (đang gọi), hoặc gác máy (đang nói chuyện). */
    public void declineOrEnd() {
        switch (state.phase) {
            case INCOMING: {
                String callId = state.callId;
                change(() -> state.end(CallState.EndReason.ENDED, null));
                repository.reject(callId, IGNORE);
                break;
            }
            case OUTGOING: {
                String callId = state.callId;
                change(() -> state.end(CallState.EndReason.ENDED, null));
                if (callId.isEmpty()) {
                    cancelWhenIdKnown = true;
                } else {
                    repository.end(callId, IGNORE);
                }
                break;
            }
            case CONNECTED:
                hangUp();
                break;
            default:
                break;
        }
    }

    /** Gác máy cuộc gọi đang nói chuyện (cũng được gọi khi người kia mất kết nối quá lâu). */
    public void hangUp() {
        if (state.phase != CallState.Phase.CONNECTED) {
            return;
        }
        String callId = state.callId;
        change(() -> state.end(CallState.EndReason.ENDED, null));
        repository.end(callId, IGNORE);
    }

    public void toggleMic() {
        state.micOn = !state.micOn;
        if (room != null) {
            room.setMic(state.micOn);
        }
        publish();
        syncMedia();
    }

    public void toggleCamera() {
        state.cameraOn = !state.cameraOn;
        if (room != null) {
            room.setCamera(state.cameraOn);
        }
        publish();
        syncMedia();
    }

    /**
     * Báo server mic, camera của mình để máy kia hiện "đã tắt mic, camera" ({@code PUT /api/calls/{id}/status}). Việc quyết định gửi gì, khi nào nằm ở
     * {@link CallMediaSync} (chỉ gửi phần chênh, một lời gọi bay một lúc, lỗi thì lần sau gửi đủ). Lỗi chỉ ghi log: hình, tiếng vẫn tắt thật qua Agora.
     * Trước khi vào phòng chưa gửi gì: vào phòng xong ({@link #afterPhaseChange}) mới gửi bù những gì mình đã tắt lúc còn đổ chuông.
     */
    private void syncMedia() {
        if (state.phase != CallState.Phase.CONNECTED || state.callId.isEmpty()) {
            return;
        }
        String callId = state.callId;
        CallMediaSync.Request request = mediaSync.next(state.micOn, state.cameraOn);
        if (request == null) {
            return;
        }
        repository.mediaStatus(callId, request.mic, request.camera, new AuthRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void data) {
                if (!callId.equals(state.callId) || state.phase != CallState.Phase.CONNECTED) {
                    return;     // kết quả của cuộc gọi đã qua: reset() ở cuộc mới đã dọn trạng thái
                }
                mediaSync.onSuccess(request);
                syncMedia();    // mình có thể đã bấm thêm trong lúc chờ
            }

            @Override
            public void onError(String message) {
                if (callId.equals(state.callId) && state.phase == CallState.Phase.CONNECTED) {
                    mediaSync.onError();
                }
                Log.w(TAG, "không báo được mic, camera: " + message);
            }
        });
    }

    /** Nối lại WebSocket giữa cuộc gọi: có thể đã lỡ PEER_MEDIA, hỏi lại mic, camera của người kia ({@code peerMic}, {@code peerCamera} ở GET /api/calls/{id}). */
    private void refreshPeerMedia() {
        if (state.phase != CallState.Phase.CONNECTED || state.callId.isEmpty()) {
            return;
        }
        String callId = state.callId;
        repository.get(callId, new AuthRepository.Callback<CallInfo>() {
            @Override
            public void onSuccess(CallInfo info) {
                if (callId.equals(state.callId) && state.phase == CallState.Phase.CONNECTED
                        && CallSignals.setPeerMedia(state, info.peerMic, info.peerCamera)) {
                    publish();
                }
            }

            @Override
            public void onError(String message) {
                // mất mạng: lần nối lại sau sẽ hỏi tiếp
            }
        });
    }

    /** Màn gọi hiện ra: gắn hình của mình và của người kia vào hai khung. */
    public void attachVideo(@Nullable FrameLayout local, @Nullable FrameLayout remote) {
        if (room != null) {
            room.attach(local, remote);
        }
    }

    /** Màn gọi đóng (cuộc gọi vẫn tiếp tục bằng tiếng): tháo hình khỏi các khung đã bị hủy. */
    public void detachVideo() {
        if (room != null) {
            room.detach();
        }
    }

    /** Màn gọi đã hiện xong lý do kết thúc: về trạng thái rảnh. */
    public void dismiss() {
        if (state.phase == CallState.Phase.ENDED) {
            state.phase = CallState.Phase.IDLE;
            state.endReason = CallState.EndReason.NONE;
            state.errorMessage = null;
            publish();
        }
    }

    // ------------------------------------------------------------------ từ server (WebSocket)

    @Override
    public void onCallEvent(@NonNull CallEvent event) {
        if (accepting && CallSignals.ACCEPTED.equals(event.type) && event.agora == null && state.callId.equals(event.callId)) {
            return;     // ACCEPTED do chính mình vừa nhận: kết quả API sẽ đưa vào phòng
        }
        applyEvent(event);
    }

    /** Nối lại WebSocket: có thể đã lỡ sự kiện lúc mất mạng, hỏi server cuộc gọi đang đổ chuông còn không. */
    @Override
    public void onConnected() {
        resync();
        refreshPeerMedia();
    }

    private void applyEvent(CallEvent event) {
        CallState.Phase before = state.phase;
        if (CallSignals.apply(state, event, System.currentTimeMillis())) {
            afterPhaseChange(before);
            publish();
        }
    }

    private void onStartResult(CallInfo info) {
        String status = info.status == null ? "" : info.status;
        switch (status) {
            case "RINGING":
                state.callId = info.callId == null ? "" : info.callId;
                long expires = CallSignals.parseMillis(info.expiresAt);
                if (expires > 0) {
                    state.expiresAtMillis = expires;
                }
                scheduleResync();
                publish();
                break;
            case "ACCEPTED":
                // người kia vừa gọi mình cùng lúc: server tự nhận, vào phòng ngay
                change(() -> {
                    state.callId = info.callId == null ? "" : info.callId;
                    if (info.agora == null) {
                        state.end(CallState.EndReason.ERROR, app.getString(R.string.call_join_failed));
                        return;
                    }
                    state.credentials = info.agora;
                    long accepted = CallSignals.parseMillis(info.acceptedAt);
                    state.acceptedAtMillis = accepted > 0 ? accepted : System.currentTimeMillis();
                    state.phase = CallState.Phase.CONNECTED;
                });
                break;
            case "BUSY":
                change(() -> state.end(CallState.EndReason.UNAVAILABLE, null));
                break;
            default:
                change(() -> state.end(CallState.EndReason.ERROR, app.getString(R.string.call_join_failed)));
                break;
        }
    }

    // ------------------------------------------------------------------ chuyển giai đoạn

    /** Sửa trạng thái rồi chạy các việc phụ của giai đoạn mới và phát bản sao cho giao diện. */
    private void change(@NonNull Runnable mutation) {
        CallState.Phase before = state.phase;
        mutation.run();
        afterPhaseChange(before);
        publish();
    }

    private void publish() {
        live.setValue(state.copy());
    }

    private void afterPhaseChange(CallState.Phase before) {
        CallState.Phase now = state.phase;
        if (now == before) {
            return;
        }
        if (before == CallState.Phase.INCOMING) {
            stopRinging();
        }
        if (now == CallState.Phase.INCOMING) {
            startRinging();
            PushNotifier.cancelCall(app, state.callId);   // đã hiện màn trả lời: thông báo đẩy (nếu có) không cần nữa
        }
        if (now == CallState.Phase.OUTGOING || now == CallState.Phase.INCOMING) {
            scheduleResync();
        } else {
            main.removeCallbacks(resync);
        }
        if (now == CallState.Phase.CONNECTED) {
            joinRoom();
            CallForegroundService.start(app, state.peerName);
            // Server (và người kia) coi như mình đang bật cả hai; nếu mình đã tắt lúc còn đổ chuông thì báo bù ngay
            mediaSync.reset();
            syncMedia();
        }
        if (before == CallState.Phase.CONNECTED) {
            leaveRoom();
            CallForegroundService.stop(app);
        }
        if (now == CallState.Phase.ENDED || now == CallState.Phase.IDLE) {
            accepting = false;
            main.removeCallbacks(peerGone);
            PushNotifier.cancelCall(app, state.callId);
        }
    }

    // ------------------------------------------------------------------ hỏi lại server

    private void scheduleResync() {
        main.removeCallbacks(resync);
        long delay = state.expiresAtMillis > 0 ? state.expiresAtMillis - System.currentTimeMillis() : DEFAULT_RING_MS;
        main.postDelayed(resync, Math.max(1_000L, delay) + RESYNC_SLACK_MS);
    }

    /** Hỏi server cuộc gọi đang đổ chuông thật sự ra sao (nối lại mạng, hoặc quá hạn mà không thấy sự kiện nào) rồi áp kết quả. */
    private void resync() {
        String callId = state.callId;
        if (callId.isEmpty() || (state.phase != CallState.Phase.OUTGOING && state.phase != CallState.Phase.INCOMING)) {
            return;
        }
        repository.get(callId, new AuthRepository.Callback<CallInfo>() {
            @Override
            public void onSuccess(CallInfo info) {
                if (!callId.equals(state.callId)) {
                    return;
                }
                CallEvent event = CallSignals.fromInfo(info);
                if (event != null) {
                    applyEvent(event);
                }
            }

            @Override
            public void onError(String message) {
                // 404 hoặc mất mạng: không kết luận gì, lần nối lại sau sẽ hỏi tiếp
            }
        });
    }

    // ------------------------------------------------------------------ phòng Agora

    /**
     * Vào phòng Agora bằng thông tin server đã ký sẵn ({@link CallState#credentials}). Mic và camera lấy theo lựa chọn hiện tại của người dùng. Bốn việc SDK báo lại:
     * người kia vào (bỏ hẹn "gác máy hộ"), người kia rời (hẹn gác máy hộ sau PEER_GONE_GRACE_MS vì server không biết khi máy người kia sập), token sắp hết hạn, và lỗi
     * (không vào được thì gác máy luôn để người kia không phải chờ trong phòng trống).
     */
    private void joinRoom() {
        RtcCredentials credentials = state.credentials;
        if (credentials == null) {
            main.post(() -> failCall(app.getString(R.string.call_join_failed)));
            return;
        }
        try {
            room = new AgoraCall(app, credentials, (int) state.peerId, new AgoraCall.Callbacks() {
                @Override
                public void onRemoteJoined() {
                    main.removeCallbacks(peerGone);
                    if (state.phase == CallState.Phase.CONNECTED) {
                        state.remoteJoined = true;
                        publish();
                    }
                }

                @Override
                public void onRemoteLeft() {
                    if (state.phase == CallState.Phase.CONNECTED) {
                        state.remoteJoined = false;
                        publish();
                        main.removeCallbacks(peerGone);
                        main.postDelayed(peerGone, PEER_GONE_GRACE_MS);
                    }
                }

                @Override
                public void onTokenWillExpire() {
                    renewToken();
                }

                @Override
                public void onFailed(@NonNull String reason) {
                    Log.w(TAG, "vào phòng thất bại: " + reason);
                    failCall(app.getString(R.string.call_join_failed));
                }
            });
            room.setMic(state.micOn);
            room.setCamera(state.cameraOn);
            if (!room.join()) {
                main.post(() -> failCall(app.getString(R.string.call_join_failed)));
            }
        } catch (Exception e) {
            Log.w(TAG, "không khởi tạo được Agora", e);
            room = null;
            main.post(() -> failCall(app.getString(R.string.call_join_failed)));
        }
    }

    private void leaveRoom() {
        main.removeCallbacks(peerGone);
        if (room != null) {
            room.leave();
            room = null;
        }
    }

    /** Không vào được phòng: báo người dùng và gác máy để người kia không phải chờ trong phòng trống. */
    private void failCall(@NonNull String message) {
        if (state.phase != CallState.Phase.CONNECTED) {
            return;
        }
        String callId = state.callId;
        change(() -> state.end(CallState.EndReason.ERROR, message));
        repository.end(callId, IGNORE);
    }

    /** Token Agora sống khoảng 1 giờ: xin token mới ở server (kết quả của {@code GET /api/calls/{id}}) rồi đưa cho SDK. */
    private void renewToken() {
        String callId = state.callId;
        repository.get(callId, new AuthRepository.Callback<CallInfo>() {
            @Override
            public void onSuccess(CallInfo info) {
                if (room != null && callId.equals(state.callId) && info.agora != null && info.agora.token != null) {
                    room.renewToken(info.agora.token);
                }
            }

            @Override
            public void onError(String message) {
                Log.w(TAG, "không gia hạn được token: " + message);
            }
        });
    }

    // ------------------------------------------------------------------ chuông

    /** Phát nhạc chuông mặc định của máy, lặp cho tới khi {@link #stopRinging} (hàm setLooping chỉ có từ Android 9). Lỗi phát chuông không được làm hỏng cuộc gọi. */
    private void startRinging() {
        try {
            Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
            ringtone = RingtoneManager.getRingtone(app, uri);
            if (ringtone != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ringtone.setLooping(true);
                }
                ringtone.play();
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "không phát được chuông", e);
        }
    }

    private void stopRinging() {
        if (ringtone != null) {
            ringtone.stop();
            ringtone = null;
        }
    }

    /** Bỏ mọi thứ (đăng xuất): rời phòng, tắt chuông, về trạng thái rảnh. Không gọi server vì phiên đã mất. */
    private void reset() {
        main.removeCallbacks(resync);
        main.removeCallbacks(peerGone);
        stopRinging();
        leaveRoom();
        CallForegroundService.stop(app);
        accepting = false;
        cancelWhenIdKnown = false;
        startSeq++;
        state.phase = CallState.Phase.IDLE;
        state.endReason = CallState.EndReason.NONE;
        state.errorMessage = null;
        state.callId = "";
        state.credentials = null;
        publish();
    }
}

package com.example.pairup.match;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.FrameLayout;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import com.example.pairup.R;
import com.example.pairup.call.AgoraCall;
import com.example.pairup.call.CallForegroundService;
import com.example.pairup.call.CallMediaSync;
import com.example.pairup.core.Event;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.data.ChatRealtime;
import com.example.pairup.data.MatchRepository;
import com.example.pairup.network.ApiModels.MatchFoundEvent;
import com.example.pairup.network.ApiModels.MatchStateInfo;
import com.example.pairup.network.ApiModels.RtcCredentials;
import com.example.pairup.network.ApiModels.SessionSignal;
import com.example.pairup.network.ApiModels.SessionSummary;

/**
 * Điều khiển LUYỆN VỚI NGƯỜI (ghép cặp ngẫu nhiên) cho cả ứng dụng, không gắn với màn hình nào, nên buổi luyện vẫn sống khi người dùng sang màn khác (cùng khuôn với
 * {@link com.example.pairup.call.CallController} của cuộc gọi bạn bè).
 *
 * <p>Gom ba nguồn: người dùng (tìm, hủy, Next, kết thúc, bật tắt mic và camera), server (kết quả API và sự kiện WebSocket {@code /user/queue/match}, {@code /user/queue/session}) và Agora SDK
 * ({@link AgoraCall}: người kia vào hoặc rời phòng, token sắp hết hạn). Trạng thái nằm trong {@link MatchState}; quy tắc cập nhật khi nhận tin nằm ở {@link MatchSignals}
 * (thuần, có test). Lớp này chỉ lo việc phụ khi giai đoạn đổi: vào hoặc rời phòng Agora, dịch vụ nền giữ micro và camera.</p>
 *
 * <p>BẢN ĐỒ CÁC LUỒNG:</p>
 * <ol>
 *   <li><b>Tìm</b>: nút "Tìm bạn luyện" ({@code FindPartnerFragment}) -> {@code MainActivity#withCallPermissions} (xin camera, micro) -> {@link #join}: vào SEARCHING ngay, chờ WebSocket nối xong
 *       rồi gọi {@code POST /api/match/join}. Kết quả MATCHED (có người đang chờ sẵn) thì vào phòng ngay; WAITING thì chờ sự kiện MATCH_FOUND.</li>
 *   <li><b>Đã ghép</b>: sự kiện MATCH_FOUND ({@link #onMatchEvent}) hoặc kết quả API -> {@link MatchSignals#applyFound} -> MATCHED -> {@link #afterPhaseChange} vào phòng Agora;
 *       {@code MainActivity#observeMatch} tự mở màn phòng.</li>
 *   <li><b>Next, kết thúc</b>: {@link #next} (rời phòng, vào SEARCHING, gọi API next) và {@link #end} (rời phòng, sang ENDED ngay, gọi API end để lấy thời lượng). Người kia kết thúc, mất kết
 *       nối quá lâu hoặc bị khóa thì server gửi SESSION_ENDED ({@link #onSessionEvent}).</li>
 *   <li><b>Lỡ tin</b> (mất mạng, mở lại app): {@link #resync} hỏi {@code GET /api/match/current} khi nối lại WebSocket, và mỗi {@link #SEARCH_POLL_MS} trong lúc đang tìm (phòng khi sự kiện
 *       MATCH_FOUND đến trước lúc app đăng ký kênh). Máy nghĩ một đằng, server nói một nẻo thì theo server.</li>
 *   <li><b>Token Agora hết hạn</b> (khoảng 1 giờ): SDK báo {@code onTokenWillExpire} -> {@link #renewToken} xin token mới bằng cùng API {@code GET /api/match/current}.</li>
 * </ol>
 *
 * <p>Mọi hàm gọi trên MAIN thread. Quyền camera và micro phải xin TRƯỚC khi gọi {@link #join}. Server yêu cầu đang nối WebSocket mới được ghép (đó là cách nó biết mình đang online),
 * nên {@link #join} tự nối và chờ tối đa {@link #CONNECT_WAIT_MS}.</p>
 */
public final class MatchController implements ChatRealtime.Listener {

    private static final String TAG = "MatchController";
    /** Chờ WebSocket nối xong tối đa chừng này rồi mới báo lỗi (server từ chối ghép khi chưa nối). */
    static final long CONNECT_WAIT_MS = 8_000L;
    /** Trong lúc đang tìm, cứ chừng này hỏi lại server một lần cho chắc (lưới an toàn khi mất sự kiện MATCH_FOUND). */
    static final long SEARCH_POLL_MS = 6_000L;
    /** Người kia rời phòng quá chừng này mà không vào lại thì coi như máy sập: kết thúc buổi hộ (server không biết vì tiếng đi thẳng giữa hai máy qua Agora). */
    static final long PEER_GONE_GRACE_MS = 15_000L;

    private static volatile MatchController instance;

    /** Gọi một lần ở {@code Application.onCreate}, SAU {@code ApiClient.init} và {@code ChatRealtime.init}. */
    public static void init(@NonNull Application app) {
        if (instance == null) {
            synchronized (MatchController.class) {
                if (instance == null) {
                    instance = new MatchController(app);
                    ChatRealtime.get().addListener(instance);
                }
            }
        }
    }

    @NonNull
    public static MatchController get() {
        MatchController current = instance;
        if (current == null) {
            throw new IllegalStateException("MatchController chưa được init trong PairUpApp");
        }
        return current;
    }

    /** Đã đăng xuất: bỏ buổi đang có (không gọi server vì đã mất phiên). Chưa init thì bỏ qua. */
    public static void onLoggedOut() {
        MatchController current = instance;
        if (current != null) {
            current.reset();
        }
    }

    private final Application app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final MatchRepository repository = new MatchRepository();
    private final MatchState state = new MatchState();
    private final MutableLiveData<MatchState> live = new MutableLiveData<>(new MatchState());
    private final MutableLiveData<Event<String>> messages = new MutableLiveData<>();
    private final CallMediaSync mediaSync = new CallMediaSync();

    @Nullable
    private AgoraCall room;
    /** Bấm tìm khi WebSocket chưa nối: chờ nối xong rồi mới gọi API. */
    private boolean pendingJoin;
    /**
     * Số lời gọi tìm, hủy, Next đang bay. Khi khác 0 thì KHÔNG hỏi lại server (kết quả lời gọi đang bay mới là điều đúng, hỏi chen vào sẽ thấy trạng thái cũ).
     */
    private int inFlight;
    /** Tăng mỗi lần hủy hoặc đổi ý: kết quả WAITING của một lời gọi tìm cũ không được kéo mình về lại trạng thái tìm sau khi đã hủy. */
    private int joinSeq;

    private final Runnable connectTimeout = this::onConnectTimeout;
    private final Runnable peerGone = this::onPeerGone;
    private final Runnable searchPoll = new Runnable() {
        @Override
        public void run() {
            if (state.phase == MatchState.Phase.SEARCHING) {
                resync();
                main.postDelayed(this, SEARCH_POLL_MS);
            }
        }
    };

    private MatchController(@NonNull Application app) {
        this.app = app;
    }

    // ------------------------------------------------------------------ cho giao diện

    /** Trạng thái hiện tại (mỗi lần đổi là một bản sao mới). */
    @NonNull
    public LiveData<MatchState> state() {
        return live;
    }

    /** Lời báo lỗi cho người dùng (không tìm được, Next lỗi...); mỗi lời chỉ hiện một lần. {@code MainActivity} hiện thành Toast. */
    @NonNull
    public LiveData<Event<String>> messages() {
        return messages;
    }

    /** Đang tìm hoặc đang trong buổi. */
    public boolean isActive() {
        return state.isActive();
    }

    // ------------------------------------------------------------------ thao tác của người dùng

    /**
     * Bấm "Tìm bạn luyện". Vào SEARCHING ngay (giao diện chuyển sang màn đang tìm), rồi gọi API khi WebSocket đã nối. Đang tìm hoặc đang trong buổi thì bỏ qua (bấm lặp lại vô hại).
     */
    public void join() {
        if (state.isActive()) {
            return;
        }
        ChatRealtime realtime = ChatRealtime.get();
        realtime.ensureStarted();
        change(() -> state.startSearching(System.currentTimeMillis()));
        joinSeq++;
        if (realtime.isConnected()) {
            callJoin();
        } else {
            pendingJoin = true;
            main.removeCallbacks(connectTimeout);
            main.postDelayed(connectTimeout, CONNECT_WAIT_MS);
        }
    }

    /**
     * Bấm "Hủy tìm kiếm". Về trạng thái rảnh ngay rồi báo server. Nếu đúng lúc đó đã được ghép thì server trả MATCHED: vào phòng luôn, không bỏ qua (người kia đã nhận cuộc).
     */
    public void leave() {
        if (state.phase != MatchState.Phase.SEARCHING) {
            return;
        }
        joinSeq++;
        boolean wasPending = pendingJoin;
        pendingJoin = false;
        main.removeCallbacks(connectTimeout);
        change(state::toIdle);
        if (wasPending) {
            return;     // chưa gọi API tìm nên không có gì để hủy trên server
        }
        inFlight++;
        repository.leave(new AuthRepository.Callback<MatchStateInfo>() {
            @Override
            public void onSuccess(MatchStateInfo info) {
                inFlight--;
                applyStateInfo(info);
            }

            @Override
            public void onError(String message) {
                inFlight--;
            }
        });
    }

    /** Bấm Next: rời buổi này và vào hàng đợi tìm người khác (server kết thúc buổi cũ với lý do NEXT). */
    public void next() {
        if (state.phase != MatchState.Phase.MATCHED) {
            return;
        }
        String sessionId = state.sessionId;
        joinSeq++;
        change(() -> state.startSearching(System.currentTimeMillis()));
        inFlight++;
        repository.next(sessionId, new AuthRepository.Callback<MatchStateInfo>() {
            @Override
            public void onSuccess(MatchStateInfo info) {
                inFlight--;
                applyStateInfo(info);
            }

            @Override
            public void onError(String message) {
                inFlight--;
                if (state.phase == MatchState.Phase.SEARCHING) {
                    change(state::toIdle);
                }
                postMessage(message);
            }
        });
    }

    /**
     * Bấm Kết thúc: rời phòng và sang màn kết thúc NGAY (không chờ server), rồi gọi API để lấy thời lượng và mã cuộc trò chuyện chính thức. Gọi lặp lại vô hại (server trả kết quả cuối).
     */
    public void end() {
        if (state.phase != MatchState.Phase.MATCHED) {
            return;
        }
        String sessionId = state.sessionId;
        long startedAt = state.startedAtMillis;
        change(() -> {
            state.durationSeconds = startedAt > 0 ? (int) Math.max(0, (System.currentTimeMillis() - startedAt) / 1000) : 0;
            state.end(MatchState.EndReason.SELF, null);
        });
        repository.end(sessionId, new AuthRepository.Callback<SessionSummary>() {
            @Override
            public void onSuccess(SessionSummary summary) {
                if (state.phase == MatchState.Phase.ENDED && sessionId.equals(state.sessionId)) {
                    state.durationSeconds = summary.durationSeconds;
                    if (summary.conversationId > 0) {
                        state.conversationId = summary.conversationId;
                    }
                    publish();
                }
            }

            @Override
            public void onError(String message) {
                // buổi đã kết thúc ở máy này; thời lượng tính tại chỗ vẫn dùng được
                Log.w(TAG, "end lỗi: " + message);
            }
        });
    }

    /** Đóng màn kết thúc buổi: về trạng thái rảnh. */
    public void dismiss() {
        if (state.phase == MatchState.Phase.ENDED) {
            change(state::toIdle);
        }
    }

    public void toggleMic() {
        if (state.phase != MatchState.Phase.MATCHED) {
            return;
        }
        state.micOn = !state.micOn;
        if (room != null) {
            room.setMic(state.micOn);
        }
        publish();
        syncMedia();
    }

    public void toggleCamera() {
        if (state.phase != MatchState.Phase.MATCHED) {
            return;
        }
        state.cameraOn = !state.cameraOn;
        if (room != null) {
            room.setCamera(state.cameraOn);
        }
        publish();
        syncMedia();
    }

    /** Gắn hình của mình và của người kia vào hai khung (gọi lại mỗi lần màn phòng hiện ra). */
    public void attachVideo(@Nullable FrameLayout local, @Nullable FrameLayout remote) {
        if (room != null) {
            room.attach(local, remote);
        }
    }

    /** Tháo hình khỏi hai khung (màn phòng bị đóng nhưng buổi vẫn tiếp tục bằng tiếng). */
    public void detachVideo() {
        if (room != null) {
            room.detach();
        }
    }

    // ------------------------------------------------------------------ nhận tin từ server

    @Override
    public void onConnected() {
        if (pendingJoin) {
            pendingJoin = false;
            main.removeCallbacks(connectTimeout);
            if (state.phase == MatchState.Phase.SEARCHING) {
                callJoin();
            }
            return;
        }
        resync();
    }

    @Override
    public void onMatchEvent(@NonNull MatchFoundEvent event) {
        if ("MATCH_FOUND".equals(event.type)) {
            changeIf(() -> MatchSignals.applyFound(state, event.session, System.currentTimeMillis()));
        }
    }

    @Override
    public void onSessionEvent(@NonNull SessionSignal event) {
        changeIf(() -> MatchSignals.applySession(state, event, System.currentTimeMillis()));
    }

    // ------------------------------------------------------------------ gọi server

    private void callJoin() {
        final int seq = joinSeq;
        inFlight++;
        repository.join(new AuthRepository.Callback<MatchStateInfo>() {
            @Override
            public void onSuccess(MatchStateInfo info) {
                inFlight--;
                if (seq != joinSeq && !"MATCHED".equals(info.status)) {
                    return;     // đã hủy hoặc đổi ý trong lúc chờ: chỉ MATCHED (đã được ghép thật) mới còn nghĩa
                }
                applyStateInfo(info);
            }

            @Override
            public void onError(String message) {
                inFlight--;
                if (seq == joinSeq && state.phase == MatchState.Phase.SEARCHING) {
                    change(state::toIdle);
                    postMessage(message);
                }
            }
        });
    }

    /** Áp kết quả {@code join, leave, next, current} của server (xem {@link MatchSignals#applyState}). */
    private void applyStateInfo(@Nullable MatchStateInfo info) {
        changeIf(() -> MatchSignals.applyState(state, info, System.currentTimeMillis()));
    }

    /**
     * Hỏi server mình đang rảnh, đang chờ hay đang trong buổi, rồi theo server. Gọi khi nối lại WebSocket (kể cả lúc mở app: khôi phục buổi đang chờ hoặc đang diễn ra) và định kỳ
     * lúc đang tìm. Không hỏi khi còn lời gọi tìm, hủy, Next đang bay.
     */
    private void resync() {
        if (inFlight > 0) {
            return;
        }
        repository.current(new AuthRepository.Callback<MatchStateInfo>() {
            @Override
            public void onSuccess(MatchStateInfo info) {
                if (inFlight == 0 && !pendingJoin) {
                    boolean wasSearching = state.phase == MatchState.Phase.SEARCHING;
                    boolean changed = MatchSignals.applyState(state, info, System.currentTimeMillis());
                    if (changed) {
                        afterPhaseChange(null);
                        publish();
                        if (wasSearching && state.phase == MatchState.Phase.IDLE) {
                            postMessage(app.getString(R.string.match_left_queue));
                        }
                    }
                }
            }

            @Override
            public void onError(String message) {
                // mất mạng: lần nối lại sau sẽ hỏi tiếp
            }
        });
    }

    private void onConnectTimeout() {
        if (pendingJoin && state.phase == MatchState.Phase.SEARCHING) {
            pendingJoin = false;
            change(state::toIdle);
            postMessage(app.getString(R.string.match_connect_failed));
        }
    }

    // ------------------------------------------------------------------ chuyển giai đoạn

    /** Sửa trạng thái (hàm trả true nếu có đổi; tên khác {@link #change} để lambda không bị mơ hồ giữa hai kiểu) rồi chạy việc phụ của giai đoạn mới và phát bản sao cho giao diện. */
    private void changeIf(@NonNull java.util.function.BooleanSupplier mutation) {
        MatchState.Phase before = state.phase;
        boolean changed = mutation.getAsBoolean();
        if (changed) {
            afterPhaseChange(before);
            publish();
        }
    }

    private void change(@NonNull Runnable mutation) {
        changeIf(() -> {
            mutation.run();
            return true;
        });
    }

    private void publish() {
        live.setValue(state.copy());
    }

    private void afterPhaseChange(@Nullable MatchState.Phase before) {
        MatchState.Phase now = state.phase;
        if (before != null && now == before) {
            return;
        }
        main.removeCallbacks(searchPoll);
        if (now == MatchState.Phase.SEARCHING) {
            main.postDelayed(searchPoll, SEARCH_POLL_MS);
        }
        boolean wasMatched = room != null;
        if (now == MatchState.Phase.MATCHED && !wasMatched) {
            joinRoom();
            CallForegroundService.start(app, state.peerName);
            // Server (và người kia) coi như mình đang bật cả hai
            mediaSync.reset();
            syncMedia();
        }
        if (now != MatchState.Phase.MATCHED && wasMatched) {
            leaveRoom();
            CallForegroundService.stop(app);
        }
    }

    // ------------------------------------------------------------------ mic, camera

    /** Báo server mic, camera của mình để máy kia hiện "đã tắt mic, camera" (xem {@link CallMediaSync}: chỉ một lời gọi bay một lúc, chỉ gửi phần khác với điều server biết). */
    private void syncMedia() {
        if (state.phase != MatchState.Phase.MATCHED) {
            return;
        }
        CallMediaSync.Request request = mediaSync.next(state.micOn, state.cameraOn);
        if (request == null) {
            return;
        }
        String sessionId = state.sessionId;
        repository.mediaStatus(sessionId, request.mic, request.camera, new AuthRepository.Callback<Void>() {
            @Override
            public void onSuccess(Void data) {
                mediaSync.onSuccess(request);
                if (sessionId.equals(state.sessionId)) {
                    syncMedia();     // trong lúc chờ mình có thể đã bấm thêm
                }
            }

            @Override
            public void onError(String message) {
                mediaSync.onError();
            }
        });
    }

    // ------------------------------------------------------------------ phòng Agora

    /**
     * Vào phòng Agora bằng thông tin server đã ký sẵn ({@link MatchState#credentials}). Người kia vào phòng thì bỏ hẹn "kết thúc hộ"; người kia rời phòng thì hẹn kết thúc hộ sau
     * {@link #PEER_GONE_GRACE_MS}. Không vào được phòng thì kết thúc buổi để người kia không phải chờ trong phòng trống.
     */
    private void joinRoom() {
        RtcCredentials credentials = state.credentials;
        if (credentials == null) {
            main.post(() -> failSession(app.getString(R.string.match_join_failed)));
            return;
        }
        try {
            room = new AgoraCall(app, credentials, (int) state.peerId, new AgoraCall.Callbacks() {
                @Override
                public void onRemoteJoined() {
                    main.removeCallbacks(peerGone);
                    if (state.phase == MatchState.Phase.MATCHED) {
                        state.remoteJoined = true;
                        publish();
                    }
                }

                @Override
                public void onRemoteLeft() {
                    if (state.phase == MatchState.Phase.MATCHED) {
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
                    failSession(app.getString(R.string.match_join_failed));
                }
            });
            room.setMic(state.micOn);
            room.setCamera(state.cameraOn);
            if (!room.join()) {
                main.post(() -> failSession(app.getString(R.string.match_join_failed)));
            }
        } catch (Exception e) {
            Log.w(TAG, "không khởi tạo được Agora", e);
            room = null;
            main.post(() -> failSession(app.getString(R.string.match_join_failed)));
        }
    }

    private void leaveRoom() {
        main.removeCallbacks(peerGone);
        if (room != null) {
            room.leave();
            room = null;
        }
    }

    /** Người kia rời phòng quá lâu: kết thúc buổi hộ (nếu không, mình ngồi trong phòng trống mãi). */
    private void onPeerGone() {
        if (state.phase == MatchState.Phase.MATCHED && !state.remoteJoined) {
            end();
        }
    }

    /** Không vào được phòng: báo người dùng và kết thúc buổi để người kia không phải chờ trong phòng trống. */
    private void failSession(@NonNull String message) {
        if (state.phase != MatchState.Phase.MATCHED) {
            return;
        }
        String sessionId = state.sessionId;
        change(() -> state.end(MatchState.EndReason.ERROR, message));
        repository.end(sessionId, new AuthRepository.Callback<SessionSummary>() {
            @Override
            public void onSuccess(SessionSummary data) {
            }

            @Override
            public void onError(String message) {
            }
        });
    }

    /** Token Agora sống khoảng 1 giờ: xin token mới ở server (kết quả của {@code GET /api/match/current}) rồi đưa cho SDK. */
    private void renewToken() {
        String sessionId = state.sessionId;
        repository.current(new AuthRepository.Callback<MatchStateInfo>() {
            @Override
            public void onSuccess(MatchStateInfo info) {
                if (room != null && sessionId.equals(state.sessionId) && info.session != null && info.session.agora != null && info.session.agora.token != null) {
                    room.renewToken(info.session.agora.token);
                }
            }

            @Override
            public void onError(String message) {
                Log.w(TAG, "không gia hạn được token: " + message);
            }
        });
    }

    // ------------------------------------------------------------------ dọn dẹp

    /** Bỏ mọi thứ (đăng xuất): rời phòng, hủy hẹn giờ, về trạng thái rảnh. Không gọi server vì phiên đã mất. */
    private void reset() {
        main.removeCallbacks(connectTimeout);
        main.removeCallbacks(peerGone);
        main.removeCallbacks(searchPoll);
        leaveRoom();
        CallForegroundService.stop(app);
        pendingJoin = false;
        inFlight = 0;
        joinSeq++;
        state.toIdle();
        publish();
    }

    private void postMessage(@Nullable String message) {
        if (message != null && !message.isEmpty()) {
            messages.setValue(new Event<>(message));
        }
    }

}

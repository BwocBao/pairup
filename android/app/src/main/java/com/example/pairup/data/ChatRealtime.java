package com.example.pairup.data;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.example.pairup.BuildConfig;
import com.example.pairup.network.ApiClient;
import com.example.pairup.network.ApiModels.AiEvent;
import com.example.pairup.network.ApiModels.AiSayRequest;
import com.example.pairup.network.ApiModels.AiSessionRef;
import com.example.pairup.network.ApiModels.CallEvent;
import com.example.pairup.network.ApiModels.DmEvent;
import com.example.pairup.network.ApiModels.DmSendRequest;
import com.example.pairup.network.ApiModels.DmTypingRequest;
import com.example.pairup.network.ApiModels.MatchFoundEvent;
import com.example.pairup.network.ApiModels.PresenceEvent;
import com.example.pairup.network.ApiModels.SessionSignal;
import com.example.pairup.network.ApiModels.WsError;
import com.example.pairup.network.PairUpStompClient;
import com.google.gson.Gson;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Kết nối THỜI GIAN THỰC (WebSocket/STOMP) của cả app, dùng chung cho mọi màn: một kết nối duy nhất (server giới hạn 5 kết nối mỗi người).
 *
 * <p><b>Khi nào nối:</b> có ít nhất một màn đang hiện VÀ đã đăng nhập. Khi app ra nền (không còn màn nào hiện) thì ngắt: hệ điều hành sẽ
 * làm chết socket nền, và server chỉ gửi thông báo đẩy FCM cho người KHÔNG có kết nối WebSocket. Đăng xuất thì ngắt ngay ({@link #stop()}).
 * Mất mạng thì {@link PairUpStompClient} tự nối lại; mỗi lần nối lại {@link Listener#onConnected()} được gọi để màn hình lấy bù tin đã lỡ.</p>
 *
 * <p><b>Kênh đang nghe:</b> {@code /user/queue/dm} (tin nhắn, xác nhận, đã đọc, đang nhập), {@code /user/queue/errors} (lỗi khi gửi tin), và
 * {@code /user/queue/presence} (bạn bè online hoặc offline), {@code /user/queue/friend}, {@code /user/queue/call} (chỉ để biết "có thông báo mới": nội dung do màn Thông báo tải lại từ server).
 * Mọi sự kiện được chuyển sang MAIN THREAD trước khi tới {@link Listener}.</p>
 */
public final class ChatRealtime {

    /** Người nghe sự kiện thời gian thực. Mọi hàm chạy trên main thread. */
    public interface Listener {
        /** Đã nối (hoặc nối lại) xong: nên lấy bù những gì đã lỡ và gửi lại các tin đang chờ. */
        default void onConnected() {
        }

        /** Sự kiện ở /user/queue/dm: MESSAGE, ACK, READ, TYPING. */
        default void onDmEvent(@NonNull DmEvent event) {
        }

        /** Có sự kiện kết bạn hoặc cuộc gọi (kênh /user/queue/friend, /user/queue/call): màn Thông báo nên tải lại danh sách. */
        default void onNotificationHint() {
        }

        /** Sự kiện cuộc gọi video ở /user/queue/call: INVITE, ACCEPTED, REJECTED, CANCELLED, EXPIRED, ENDED. */
        default void onCallEvent(@NonNull CallEvent event) {
        }

        /** Sự kiện luyện với người ở kênh /user/queue/match: MATCH_FOUND (đã tìm được người, vào phòng ngay bằng session.agora). */
        default void onMatchEvent(@NonNull MatchFoundEvent event) {
        }

        /** Sự kiện của buổi luyện đang diễn ra ở kênh /user/queue/session: PEER_DISCONNECTED, PEER_RECONNECTED, PEER_MEDIA, SESSION_ENDED. */
        default void onSessionEvent(@NonNull SessionSignal event) {
        }

        /** Một người bạn vừa online hoặc offline (kênh /user/queue/presence). Chỉ có với bạn bè đã cho phép hiện trạng thái. */
        default void onPresenceEvent(@NonNull PresenceEvent event) {
        }

        /**
         * Sự kiện của gia sư AI ở kênh /user/queue/ai: ACK, REPLY_SENTENCE (từng câu, đến NGAY khi mô hình viết xong câu đó), REPLY_END, CORRECTION,
         * HINT, INTERRUPTED, LIMIT_REACHED, ERROR. Các sự kiện của một lượt khớp theo {@code turnIndex}, không dựa vào thứ tự giữa ACK và REPLY_SENTENCE.
         */
        default void onAiEvent(@NonNull AiEvent event) {
        }

        /** Lỗi khi gửi ({@code details.clientMsgId} cho biết lỗi của tin nào), ví dụ BLOCKED, TOO_MANY_REQUESTS. */
        default void onSendError(@NonNull WsError error) {
        }
    }

    private static volatile ChatRealtime instance;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Gson gson = new Gson();
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    /** Client hiện tại. {@link PairUpStompClient#stop()} tắt hẳn đối tượng (không dùng lại được), nên mỗi lần nối mới tạo một client mới. */
    private volatile PairUpStompClient client;
    private volatile int startedActivities;   // đọc được từ luồng nhận FCM
    private boolean running;

    /**
     * Đếm số màn hình (Activity) đang hiện: có ít nhất một thì nối WebSocket, về 0 (app ra nền) thì ngắt. Các hàm vòng đời còn lại để trống vì không cần.
     */
    private ChatRealtime(Application app) {
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityStarted(@NonNull Activity activity) {
                startedActivities++;
                ensureStarted();
            }

            @Override
            public void onActivityStopped(@NonNull Activity activity) {
                startedActivities = Math.max(0, startedActivities - 1);
                if (startedActivities == 0) {
                    stop();
                }
            }

            @Override
            public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {
            }

            @Override
            public void onActivityResumed(@NonNull Activity activity) {
            }

            @Override
            public void onActivityPaused(@NonNull Activity activity) {
            }

            @Override
            public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) {
            }

            @Override
            public void onActivityDestroyed(@NonNull Activity activity) {
            }
        });
    }

    /** Gọi một lần ở {@code Application.onCreate}, SAU {@code ApiClient.init}. */
    public static void init(Application app) {
        if (instance == null) {
            synchronized (ChatRealtime.class) {
                if (instance == null) {
                    instance = new ChatRealtime(app);
                }
            }
        }
    }

    public static ChatRealtime get() {
        ChatRealtime current = instance;
        if (current == null) {
            throw new IllegalStateException("ChatRealtime chưa được init trong PairUpApp");
        }
        return current;
    }

    /** Ngắt nếu đã khởi tạo (dùng khi đăng xuất, kể cả lúc chưa init). */
    public static void stopIfInitialized() {
        ChatRealtime current = instance;
        if (current != null) {
            current.stop();
        }
    }

    // ------------------------------------------------------------------ nối / ngắt

    /**
     * Tạo một client STOMP mới và đăng ký bốn kênh riêng. Mọi sự kiện được chuyển sang main thread rồi mới tới các Listener. Đăng ký kênh TRƯỚC khi nối được phép:
     * thư viện tự đăng ký lại sau mỗi lần nối lại.
     */
    private PairUpStompClient newClient() {
        PairUpStompClient created = new PairUpStompClient(webSocketUrl(BuildConfig.API_BASE_URL), ApiClient.get().http(), ApiClient.get().session(),
                new PairUpStompClient.Listener() {
                    @Override
                    public void onConnected() {
                        main.post(() -> {
                            for (Listener l : listeners) {
                                l.onConnected();
                            }
                        });
                    }

                    @Override
                    public void onMessage(String destination, String body) {
                        main.post(() -> dispatch(destination, body));
                    }
                });
        created.subscribe("dm", "/user/queue/dm");
        created.subscribe("err", "/user/queue/errors");
        created.subscribe("friend", "/user/queue/friend");
        created.subscribe("call", "/user/queue/call");
        created.subscribe("match", "/user/queue/match");
        created.subscribe("session", "/user/queue/session");
        created.subscribe("presence", "/user/queue/presence");
        created.subscribe("ai", "/user/queue/ai");
        return created;
    }

    /** Nối nếu đã đăng nhập và chưa nối. Gọi lặp lại vô hại. */
    public synchronized void ensureStarted() {
        if (!running && ApiClient.get().hasSession()) {
            running = true;
            client = newClient();
            client.start();
        }
    }

    /** Ngắt kết nối (ra nền, đăng xuất). Nối lại bằng {@link #ensureStarted()}. */
    public synchronized void stop() {
        if (running) {
            running = false;
            client.stop();      // đối tượng này hết dùng được; lần nối sau tạo client mới
        }
    }

    /** Có màn hình nào của app đang hiện (không ở nền) hay không. */
    public boolean isAppVisible() {
        return startedActivities > 0;
    }

    public boolean isConnected() {
        PairUpStompClient current = client;
        return current != null && current.isConnected();
    }

    public void addListener(@NonNull Listener listener) {
        listeners.addIfAbsent(listener);
    }

    public void removeListener(@NonNull Listener listener) {
        listeners.remove(listener);
    }

    // ------------------------------------------------------------------ gửi

    /**
     * Gửi một tin qua {@code /app/dm/send}. Trả {@code false} nếu chưa nối (tin KHÔNG được gửi: giữ trạng thái "đang gửi" và gửi lại khi
     * {@link Listener#onConnected()}). Gửi lại với đúng {@code clientMsgId} cũ thì server không tạo tin thứ hai.
     */
    public boolean sendMessage(long conversationId, @NonNull String clientMsgId, @NonNull String content) {
        PairUpStompClient current = client;
        return current != null && current.send("/app/dm/send", gson.toJson(new DmSendRequest(conversationId, clientMsgId, content)));
    }

    /** Báo "đang nhập" qua {@code /app/dm/typing}. Chỉ báo tức thời; không nối thì bỏ qua. */
    public void sendTyping(long conversationId) {
        PairUpStompClient current = client;
        if (current != null) {
            current.send("/app/dm/typing", gson.toJson(new DmTypingRequest(conversationId)));
        }
    }

    // ------------------------------------------------------------------ gia sư AI

    /**
     * Người học nói một lượt: gửi {@code /app/ai/say}. Trả {@code false} nếu chưa nối (lượt KHÔNG được gửi). Kết quả đến ở {@link Listener#onAiEvent}
     * (ACK rồi lời đáp từng câu); lỗi (TURN_PENDING, SESSION_NOT_ACTIVE...) đến ở {@link Listener#onSendError} với {@code details.clientTurnId}.
     */
    public boolean sendAiSay(@NonNull String sessionId, @NonNull String text, @Nullable Double sttConfidence, @Nullable Double speakingSeconds,
                             @NonNull String clientTurnId) {
        PairUpStompClient current = client;
        return current != null && current.send("/app/ai/say", gson.toJson(new AiSayRequest(sessionId, text, sttConfidence, speakingSeconds, clientTurnId)));
    }

    /** "Tôi nên nói gì?": gửi {@code /app/ai/hint}; gợi ý đến ở {@link Listener#onAiEvent} (HINT), mất vài giây khi do AI nghĩ. */
    public boolean sendAiHint(@NonNull String sessionId) {
        PairUpStompClient current = client;
        return current != null && current.send("/app/ai/hint", gson.toJson(new AiSessionRef(sessionId)));
    }

    /** Ngắt gia sư đang nói/nghĩ: gửi {@code /app/ai/interrupt}; trả lời INTERRUPTED. */
    public boolean sendAiInterrupt(@NonNull String sessionId) {
        PairUpStompClient current = client;
        return current != null && current.send("/app/ai/interrupt", gson.toJson(new AiSessionRef(sessionId)));
    }

    // ------------------------------------------------------------------ nội bộ

    private void dispatch(String destination, String body) {
        try {
            if (destination != null && destination.endsWith("/queue/dm")) {
                DmEvent event = gson.fromJson(body, DmEvent.class);
                if (event != null && event.type != null) {
                    for (Listener l : listeners) {
                        l.onDmEvent(event);
                    }
                }
            } else if (destination != null && (destination.endsWith("/queue/friend") || destination.endsWith("/queue/call"))) {
                if (destination.endsWith("/queue/call")) {
                    CallEvent event = gson.fromJson(body, CallEvent.class);
                    if (event != null && event.type != null) {
                        for (Listener l : listeners) {
                            l.onCallEvent(event);
                        }
                    }
                }
                for (Listener l : listeners) {
                    l.onNotificationHint();
                }
            } else if (destination != null && destination.endsWith("/queue/match")) {
                MatchFoundEvent event = gson.fromJson(body, MatchFoundEvent.class);
                if (event != null && event.type != null) {
                    for (Listener l : listeners) {
                        l.onMatchEvent(event);
                    }
                }
            } else if (destination != null && destination.endsWith("/queue/session")) {
                SessionSignal event = gson.fromJson(body, SessionSignal.class);
                if (event != null && event.type != null) {
                    for (Listener l : listeners) {
                        l.onSessionEvent(event);
                    }
                }
            } else if (destination != null && destination.endsWith("/queue/presence")) {
                PresenceEvent event = gson.fromJson(body, PresenceEvent.class);
                if (event != null && event.userId > 0) {
                    for (Listener l : listeners) {
                        l.onPresenceEvent(event);
                    }
                }
            } else if (destination != null && destination.endsWith("/queue/ai")) {
                AiEvent event = gson.fromJson(body, AiEvent.class);
                if (event != null && event.type != null) {
                    for (Listener l : listeners) {
                        l.onAiEvent(event);
                    }
                }
            } else if (destination != null && destination.endsWith("/queue/errors")) {
                WsError error = gson.fromJson(body, WsError.class);
                if (error != null) {
                    for (Listener l : listeners) {
                        l.onSendError(error);
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // JSON lạ: bỏ qua, không làm sập app vì một sự kiện hỏng
        }
    }

    /** "http://10.0.2.2:8080/" thành "ws://10.0.2.2:8080/ws"; "https://..." thành "wss://...". */
    static String webSocketUrl(String apiBaseUrl) {
        String base = apiBaseUrl.endsWith("/") ? apiBaseUrl : apiBaseUrl + "/";
        String scheme = base.startsWith("https://") ? "wss://" + base.substring("https://".length()) : "ws://" + base.substring("http://".length());
        return scheme + "ws";
    }
}

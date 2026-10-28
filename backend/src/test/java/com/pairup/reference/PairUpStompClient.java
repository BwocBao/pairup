package com.pairup.reference;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

/**
 * CLIENT STOMP MẪU CHO APP ANDROID (Java 8, chỉ cần OkHttp). Bản tham khảo để COPY vào dự án Android (đổi tên gói cho hợp).
 * File này có test tự động chạy với server thật: backend/src/test/java/com/pairup/reference/PairUpStompClientTest.java.
 * Xem hướng dẫn đầy đủ ở docs/android-guide.md và docs/websocket.md.
 *
 * LÀM GIÚP ÁP DỤNG ĐỦ CÁC QUY TẮC CỦA SERVER:
 *  - Gửi CONNECT kèm "Authorization: Bearer <token>" (token KHÔNG đặt trên đường dẫn).
 *  - Nhịp tim: khai heart-beat 10000,10000; cứ 10 giây gửi một ký tự xuống dòng; không nghe gì từ server quá 25 giây thì coi là kết nối chết.
 *  - Tự nối lại khi mất kết nối: chờ 1, 2, 4, 8, 16, tối đa 30 giây, cộng một chút ngẫu nhiên (để nhiều máy không cùng nối một lúc).
 *  - Sau mỗi lần nối lại tự ĐĂNG KÝ LẠI các kênh đã đăng ký (kết nối mới không nhớ gì).
 *  - Bị từ chối vì token (khung ERROR UNAUTHORIZED, hoặc server đóng với mã 4401 REVOKED): xin token MỚI từ TokenProvider rồi nối lại.
 *    Hai lần từ chối liên tiếp dù đã xin token mới, hoặc TokenProvider báo hết cách (AuthLostException): dừng hẳn và gọi onAuthLost
 *    để app đưa người dùng về màn Đăng nhập.
 *  - Server báo lỗi KHÁC (FORBIDDEN_DESTINATION: đăng ký kênh bị cấm; TOO_MANY_CONNECTIONS...): báo onServerError rồi DỪNG, không tự nối
 *    lại (nối lại cũng lỗi y như cũ). App sửa lỗi rồi tạo đối tượng mới.
 *
 * LUỒNG (callback của Listener chạy trên MỘT luồng nền riêng của lớp này, KHÔNG phải luồng giao diện: app phải chuyển sang luồng chính
 * trước khi đụng tới giao diện, ví dụ bằng LiveData.postValue hoặc Handler(Looper.getMainLooper())).
 *
 * GIỚI HẠN CỦA BẢN MẪU: không mã hóa/giải mã ký tự đặc biệt trong header theo STOMP 1.2 (các header ta dùng chỉ có chữ, số, "/", "-" nên
 * không cần); nội dung (body) là JSON dạng chuỗi, tự dùng Gson/Moshi để chuyển.
 */
public final class PairUpStompClient {

    /** Cấp access token cho lần CONNECT. Do app cài đặt, thường bọc lại TokenStore và gọi POST /api/auth/refresh. */
    public interface TokenProvider {
        /**
         * @param forceRefresh true nghĩa là token đang giữ bị server từ chối: BẮT BUỘC làm mới bằng refresh token, đừng trả lại token cũ.
         * @return access token còn hạn
         * @throws AuthLostException refresh token cũng không dùng được (hết hạn, bị thu hồi, 401): phải đăng nhập lại
         * @throws Exception         lỗi tạm thời (mất mạng...): lớp này sẽ thử lại sau
         */
        String accessToken(boolean forceRefresh) throws Exception;
    }

    /** Báo "không còn cách nào xin được token", app phải đưa người dùng về màn Đăng nhập. */
    public static class AuthLostException extends Exception {
        public AuthLostException(String message) {
            super(message);
        }
    }

    /** Các sự kiện gửi cho app. Mọi hàm đều tùy chọn (mặc định không làm gì). */
    public interface Listener {
        /** Đã nối xong và được server chấp nhận. Các kênh đã đăng ký đã được đăng ký lại. */
        default void onConnected() {
        }

        /** Có tin từ một kênh: destination (ví dụ "/user/queue/dm") và nội dung JSON. */
        default void onMessage(String destination, String body) {
        }

        /** Server gửi khung ERROR (ví dụ UNAUTHORIZED, TOO_MANY_CONNECTIONS, FORBIDDEN_DESTINATION). */
        default void onServerError(String code) {
        }

        /** Kết nối đóng. closeCode: 4401 REVOKED, 4408 MAX_AGE, 4400 NO_CONNECT, 1009 quá lớn, 1006 mất mạng... willReconnect: lớp này sẽ tự nối lại. */
        default void onDisconnected(int closeCode, String reason, boolean willReconnect) {
        }

        /** Hết cách xin token: dừng hẳn, đưa người dùng về màn Đăng nhập. */
        default void onAuthLost() {
        }
    }

    private static final long HEARTBEAT_MS = 10_000;
    private static final int MAX_CONSECUTIVE_AUTH_FAILURES = 2;

    private final String url;
    private final OkHttpClient http;
    private final TokenProvider tokens;
    private final Listener listener;
    private final long initialBackoffMs;
    private final long maxBackoffMs;
    private final Random random = new Random();
    private final ScheduledExecutorService exec;

    /** Các kênh đã đăng ký (id -> destination), để đăng ký lại sau mỗi lần nối. Chỉ đụng tới trên luồng exec (hoặc dưới khóa). */
    private final Map<String, String> subscriptions = new LinkedHashMap<>();

    // --- trạng thái; chỉ ghi trên luồng exec, đọc được từ luồng khác nhờ volatile ---
    private volatile boolean running;
    private volatile boolean connected;
    private volatile WebSocket socket;
    private boolean connecting;
    private int generation;                    // tăng mỗi lần mở socket mới, để bỏ qua callback muộn của socket cũ
    private int attempt;                       // số lần nối lại liên tiếp (tính thời gian chờ)
    private int consecutiveAuthFailures;
    private boolean forceRefreshNext;
    private boolean stopAfterClose;            // server báo lỗi không phải do token: đừng nối lại liên tục
    private String pendingToken;
    private long lastReceivedAt;
    private ScheduledFuture<?> reconnectFuture;
    private ScheduledFuture<?> heartbeatFuture;
    private ScheduledFuture<?> watchdogFuture;

    /** @param url ví dụ "ws://10.0.2.2:8080/ws" (máy ảo) hoặc "wss://api.ten-mien.com/ws" (chạy thật) */
    public PairUpStompClient(String url, OkHttpClient http, TokenProvider tokens, Listener listener) {
        this(url, http, tokens, listener, 1_000, 30_000);
    }

    /** Có thể chỉnh thời gian chờ nối lại (chủ yếu để test chạy nhanh). */
    public PairUpStompClient(String url, OkHttpClient http, TokenProvider tokens, Listener listener,
                             long initialBackoffMs, long maxBackoffMs) {
        this.url = url;
        this.http = http;
        this.tokens = tokens;
        this.listener = listener;
        this.initialBackoffMs = initialBackoffMs;
        this.maxBackoffMs = maxBackoffMs;
        ThreadFactory daemon = r -> {
            Thread t = new Thread(r, "pairup-stomp");
            t.setDaemon(true);
            return t;
        };
        this.exec = Executors.newSingleThreadScheduledExecutor(daemon);
    }

    // ------------------------------------------------------------------ API cho app

    /** Bắt đầu kết nối (và tự nối lại khi mất). Gọi sau khi người dùng đã đăng nhập. */
    public void start() {
        post(() -> {
            if (running) {
                return;
            }
            running = true;
            attempt = 0;
            consecutiveAuthFailures = 0;
            forceRefreshNext = false;
            connectNow();
        });
    }

    /** Dừng HẲN (đăng xuất, thoát app). Không dùng lại được đối tượng này sau khi dừng; tạo đối tượng mới khi cần. */
    public void stop() {
        post(() -> {
            running = false;
            cancelTimers();
            WebSocket s = socket;
            if (s != null) {
                if (connected) {
                    s.send("DISCONNECT\n\n\0");
                }
                s.close(1000, "bye");
            }
            connected = false;
            exec.shutdown();
        });
    }

    /**
     * Đăng ký nghe một kênh, ví dụ subscribe("dm", "/user/queue/dm"). Gọi trước hay sau khi nối đều được: lớp này nhớ và tự đăng ký lại
     * mỗi lần nối. id là mã bạn tự đặt, duy nhất cho mỗi đăng ký.
     */
    public void subscribe(String id, String destination) {
        post(() -> {
            subscriptions.put(id, destination);
            if (connected) {
                sendRaw(subscribeFrame(id, destination));
            }
        });
    }

    public void unsubscribe(String id) {
        post(() -> {
            subscriptions.remove(id);
            if (connected) {
                sendRaw("UNSUBSCRIBE\nid:" + id + "\n\n\0");
            }
        });
    }

    /**
     * Gửi một khung SEND. Trả false nếu CHƯA kết nối (app phải tự giữ lại để gửi sau, ví dụ tin nhắn đang ở trạng thái "đang gửi" và
     * gửi lại với ĐÚNG clientMsgId cũ khi nối lại).
     */
    public boolean send(String destination, String jsonBody) {
        WebSocket s = socket;
        if (!connected || s == null) {
            return false;
        }
        return s.send("SEND\ndestination:" + destination + "\ncontent-type:application/json\n\n" + jsonBody + "\0");
    }

    public boolean isConnected() {
        return connected;
    }

    /**
     * Gọi khi hệ điều hành báo CÓ MẠNG TRỞ LẠI (ConnectivityManager.NetworkCallback.onAvailable): nối ngay thay vì chờ hết thời gian đếm.
     * Đang nối hoặc đã nối thì không làm gì.
     */
    public void reconnectNow() {
        post(() -> {
            if (!running || connected || connecting) {
                return;
            }
            if (reconnectFuture != null) {
                reconnectFuture.cancel(false);
            }
            connectNow();
        });
    }

    // ------------------------------------------------------------------ nối

    /** Chạy trên luồng exec. */
    private void connectNow() {
        if (!running || connected || connecting) {
            return;
        }
        String token;
        try {
            token = tokens.accessToken(forceRefreshNext);
        } catch (AuthLostException e) {
            giveUp();
            return;
        } catch (Exception e) {
            scheduleReconnect();                       // lỗi tạm thời (mất mạng khi làm mới token...)
            return;
        }
        forceRefreshNext = false;
        pendingToken = token;
        connecting = true;
        final int gen = ++generation;
        socket = http.newWebSocket(new Request.Builder().url(url).build(), new WebSocketListener() {
            @Override
            public void onOpen(WebSocket ws, Response response) {
                post(() -> {
                    if (gen == generation && running) {
                        // CONNECT là khung ĐẦU TIÊN và PHẢI gửi ngay (trong 5 giây), kèm token
                        ws.send("CONNECT\naccept-version:1.2\nheart-beat:" + HEARTBEAT_MS + "," + HEARTBEAT_MS
                                + "\nAuthorization:Bearer " + pendingToken + "\n\n\0");
                    }
                });
            }

            @Override
            public void onMessage(WebSocket ws, String text) {
                post(() -> {
                    if (gen == generation) {
                        handleText(text);
                    }
                });
            }

            @Override
            public void onClosing(WebSocket ws, int code, String reason) {
                ws.close(1000, null);                  // hoàn tất bắt tay đóng từ phía server
            }

            @Override
            public void onClosed(WebSocket ws, int code, String reason) {
                post(() -> handleClosed(gen, code, reason));
            }

            @Override
            public void onFailure(WebSocket ws, Throwable t, Response response) {
                post(() -> handleClosed(gen, 1006, t.getMessage()));
            }
        });
    }

    // ------------------------------------------------------------------ nhận (chạy trên luồng exec)

    private void handleText(String text) {
        lastReceivedAt = System.currentTimeMillis();
        if (text.trim().isEmpty()) {
            return;                                    // nhịp tim của server
        }
        String body = text.endsWith("\0") ? text.substring(0, text.length() - 1) : text;
        int split = body.indexOf("\n\n");
        String head = split < 0 ? body : body.substring(0, split);
        String content = split < 0 ? "" : body.substring(split + 2);
        String[] lines = head.split("\n");
        Map<String, String> headers = new LinkedHashMap<>();
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            if (colon > 0 && !headers.containsKey(lines[i].substring(0, colon))) {
                headers.put(lines[i].substring(0, colon), lines[i].substring(colon + 1));
            }
        }
        switch (lines[0].trim()) {
            case "CONNECTED":
                onConnectedFrame();
                break;
            case "MESSAGE":
                listener.onMessage(headers.get("destination"), content);
                break;
            case "ERROR":
                String code = headers.get("message");
                listener.onServerError(code);
                if ("UNAUTHORIZED".equals(code)) {
                    consecutiveAuthFailures++;
                    forceRefreshNext = true;
                } else {
                    // FORBIDDEN_DESTINATION, TOO_MANY_CONNECTIONS...: lỗi của app hoặc đã quá giới hạn, nối lại cũng lỗi y như cũ.
                    // Không tự nối lại (tránh vòng lặp nối rồi bị đóng); app sửa lỗi rồi gọi start() với đối tượng mới.
                    stopAfterClose = true;
                }
                break;                                 // server đóng kết nối ngay sau ERROR, xử lý tiếp ở handleClosed
            default:
                break;
        }
    }

    private void onConnectedFrame() {
        connecting = false;
        connected = true;
        attempt = 0;
        consecutiveAuthFailures = 0;
        forceRefreshNext = false;
        lastReceivedAt = System.currentTimeMillis();
        // Kết nối mới không nhớ gì: đăng ký lại mọi kênh
        for (Map.Entry<String, String> e : subscriptions.entrySet()) {
            sendRaw(subscribeFrame(e.getKey(), e.getValue()));
        }
        cancelHeartbeat();
        heartbeatFuture = exec.scheduleAtFixedRate(() -> sendRaw("\n"), HEARTBEAT_MS, HEARTBEAT_MS, TimeUnit.MILLISECONDS);
        watchdogFuture = exec.scheduleAtFixedRate(() -> {
            // Không nghe gì từ server (kể cả nhịp tim) quá 2,5 chu kỳ: coi là kết nối chết (mất sóng không báo), hủy để nối lại
            if (connected && System.currentTimeMillis() - lastReceivedAt > HEARTBEAT_MS * 5 / 2) {
                WebSocket s = socket;
                if (s != null) {
                    s.cancel();
                }
            }
        }, HEARTBEAT_MS, HEARTBEAT_MS, TimeUnit.MILLISECONDS);
        listener.onConnected();
    }

    private void handleClosed(int gen, int code, String reason) {
        if (gen != generation) {
            return;                                    // callback muộn của một socket cũ
        }
        connected = false;
        connecting = false;
        cancelHeartbeat();
        if (code == 4401) {
            consecutiveAuthFailures++;                 // phiên bị thu hồi: lần sau phải xin token mới
            forceRefreshNext = true;
        }
        boolean authGivenUp = consecutiveAuthFailures >= MAX_CONSECUTIVE_AUTH_FAILURES;
        boolean reconnect = running && !authGivenUp && !stopAfterClose;
        listener.onDisconnected(code, reason, reconnect);
        if (stopAfterClose) {
            running = false;
            cancelTimers();
        } else if (authGivenUp && running) {
            giveUp();
        } else if (reconnect) {
            scheduleReconnect();
        }
    }

    // ------------------------------------------------------------------ nối lại

    private void scheduleReconnect() {
        if (!running) {
            return;
        }
        long base = Math.min(maxBackoffMs, initialBackoffMs * (1L << Math.min(attempt, 20)));
        long delay = base + random.nextInt((int) Math.max(1, base / 4));    // cộng ngẫu nhiên tới 25%
        attempt++;
        if (reconnectFuture != null) {
            reconnectFuture.cancel(false);
        }
        reconnectFuture = exec.schedule(this::connectNow, delay, TimeUnit.MILLISECONDS);
    }

    private void giveUp() {
        running = false;
        cancelTimers();
        WebSocket s = socket;
        if (s != null) {
            s.cancel();
        }
        listener.onAuthLost();
    }

    // ------------------------------------------------------------------ tiện ích

    /** Đưa việc vào luồng nền của lớp này; bỏ qua nếu đã dừng (callback muộn của OkHttp sau stop() không được làm nổ). */
    private void post(Runnable task) {
        try {
            exec.execute(task);
        } catch (RejectedExecutionException ignored) {
            // đã stop()
        }
    }

    private void sendRaw(String frame) {
        WebSocket s = socket;
        if (s != null) {
            s.send(frame);
        }
    }

    private static String subscribeFrame(String id, String destination) {
        return "SUBSCRIBE\nid:" + id + "\ndestination:" + destination + "\n\n\0";
    }

    private void cancelHeartbeat() {
        if (heartbeatFuture != null) {
            heartbeatFuture.cancel(false);
            heartbeatFuture = null;
        }
        if (watchdogFuture != null) {
            watchdogFuture.cancel(false);
            watchdogFuture = null;
        }
    }

    private void cancelTimers() {
        cancelHeartbeat();
        if (reconnectFuture != null) {
            reconnectFuture.cancel(false);
            reconnectFuture = null;
        }
    }
}

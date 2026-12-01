package com.example.pairup.ai;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.pairup.R;
import com.example.pairup.core.Event;
import com.example.pairup.data.AiRepository;
import com.example.pairup.data.AuthRepository;
import com.example.pairup.data.ChatRealtime;
import com.example.pairup.network.ApiModels.AiEvent;
import com.example.pairup.network.ApiModels.AiHintSuggestion;
import com.example.pairup.network.ApiModels.AiSession;
import com.example.pairup.network.ApiModels.AiSessionDetail;
import com.example.pairup.network.ApiModels.AiSessionPage;
import com.example.pairup.network.ApiModels.AiTurn;
import com.example.pairup.network.ApiModels.StartedAiSession;
import com.example.pairup.network.ApiModels.WsError;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Một buổi luyện nói với gia sư AI: bắt đầu (hoặc tiếp tục) buổi qua API, rồi hội thoại qua WebSocket ({@code /app/ai/say}, sự kiện ở
 * {@code /user/queue/ai}). Giữ trạng thái qua xoay màn hình; phần nghe (STT) và đọc (TTS) ở {@link PracticeFragment}.
 *
 * <p>Luồng một lượt: {@link #say} gửi lời người học → gia sư đáp TỪNG CÂU ({@link #getSpeak()} phát từng câu để màn hình đưa vào hàng đợi TTS ngay)
 * → hết lời đáp. Thẻ sửa lỗi đến riêng, có thể muộn hơn lời đáp (xem {@link AiTurnTracker}). Mọi hàm gọi và mọi callback ở main thread.</p>
 */
public class AiPracticeViewModel extends AndroidViewModel implements ChatRealtime.Listener {

    /** Chờ lời đáp quá lâu thì ngắt lượt này (server hủy lượt đang chờ) để người học nói lại được. */
    static final long REPLY_TIMEOUT_MS = 45_000L;
    private static final long HINT_TIMEOUT_MS = 20_000L;
    private static final String CORRECTION_IMMEDIATE = "IMMEDIATE";
    /** Đồng hồ của từng buổi lúc rời màn, để buổi tiếp tục chạy tiếp từ đó. */
    private static final String CLOCK_PREFS = "ai_practice_clock";
    /** Số buổi cũ tối đa ghép lại khi một cuộc trò chuyện được tiếp tục nhiều lần. */
    private static final int MAX_CHAIN = 5;

    /** Trạng thái hiển thị; mọi trường chỉ được sửa ở main thread rồi {@code publish()}. */
    public static final class Model {
        public static final int STARTING = 0;
        public static final int START_FAILED = 1;
        public static final int ACTIVE = 2;
        public static final int ENDING = 3;

        public int status = STARTING;
        @Nullable
        public String startError;
        @Nullable
        public String sessionId;
        @Nullable
        public String openingLine;
        public List<String> suggestedPhrases = Collections.emptyList();
        public int remainingToday;
        /** Mốc {@link SystemClock#elapsedRealtime()} lúc bắt đầu buổi (đồng hồ ở góc màn hình). */
        public long startedAtElapsed;
        /** Câu gia sư nói ngay trước lượt hiện tại (bong bóng đang trả lời). */
        public String aiLine = "";
        /** Hội thoại đã qua (gồm cả buổi cũ khi tiếp tục); {@code historyVersion} đổi thì màn vẽ lại. */
        public final List<ConversationHistory.Entry> history = new ArrayList<>();
        public int historyVersion;
        /** Số lượt người học đã gửi trong buổi này. */
        public int turnCount;
        /** Đang chờ gia sư đáp (đang nghĩ hoặc đang đáp từng câu). */
        public boolean waiting;
        /** Lời người học ở lượt gần nhất. */
        public String lastUserText = "";
        /** Lời gia sư đáp ở lượt gần nhất (các câu đã đến, nối nhau). Rỗng khi chưa có câu nào. */
        public String reply = "";
        public boolean replyDone;
        /** Thẻ sửa lỗi của lượt gần nhất; null nếu chưa có hoặc không có lỗi. */
        @Nullable
        public TutorCorrection correction;
        /** Đã hết lời đáp mà chưa có thẻ: hiện "chưa có lỗi nào" (thẻ đến muộn sẽ thay). Chỉ đúng khi buổi sửa lỗi ngay. */
        public boolean correctionEnabled = true;
        public boolean hintLoading;
        public List<AiHintSuggestion> hints = Collections.emptyList();
        /** MAX_TURNS hoặc MAX_DURATION khi buổi chạm giới hạn; null nếu chưa. */
        @Nullable
        public String limitReason;
    }

    private final AiRepository repository = new AiRepository();
    private final ChatRealtime realtime = ChatRealtime.get();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final MutableLiveData<Model> model = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> speak = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> message = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> openResult = new MutableLiveData<>();
    private final MutableLiveData<Event<Boolean>> exit = new MutableLiveData<>();

    private final Model state = new Model();
    private AiTurnTracker tracker = new AiTurnTracker();
    private boolean initialized;
    private String scenarioId;
    @Nullable
    private String resumeSessionId;
    @Nullable
    private String pendingClientTurnId;
    private int sentencesThisTurn;
    private Runnable replyTimeout;
    private Runnable hintTimeout;

    public AiPracticeViewModel(@NonNull Application application) {
        super(application);
        realtime.addListener(this);
        realtime.ensureStarted();
    }

    /** Gọi một lần khi mở màn: chủ đề, hoặc mã buổi cũ để tiếp tục (khi đó chủ đề lấy theo buổi cũ). Gọi lại (xoay màn hình) không làm gì. */
    public void init(@NonNull String scenarioId, @Nullable String resumeSessionId) {
        if (initialized) {
            return;
        }
        initialized = true;
        this.scenarioId = scenarioId;
        this.resumeSessionId = resumeSessionId;
        start();
    }

    public LiveData<Model> getModel() {
        return model;
    }

    /** Từng câu gia sư vừa nói: đưa vào hàng đợi đọc ngay. */
    public LiveData<Event<String>> getSpeak() {
        return speak;
    }

    public LiveData<Event<String>> getMessage() {
        return message;
    }

    /** Mã buổi để mở màn nhận xét (sau khi kết thúc buổi có lượt nói). */
    public LiveData<Event<String>> getOpenResult() {
        return openResult;
    }

    /** Thoát không có nhận xét (buổi chưa có lượt nào). */
    public LiveData<Event<Boolean>> getExit() {
        return exit;
    }

    @NonNull
    public Model current() {
        return state;
    }

    // ------------------------------------------------------------------ bắt đầu

    public void retryStart() {
        if (state.status == Model.START_FAILED) {
            start();
        }
    }

    private void start() {
        state.status = Model.STARTING;
        state.startError = null;
        publish();
        begin(true);
    }

    /**
     * Gọi API bắt đầu hoặc tiếp tục. Đang có buổi cũ chạy dở (409 AI_SESSION_ACTIVE, ví dụ người học thoát ngang lần trước) thì kết thúc buổi đó rồi thử
     * lại ĐÚNG MỘT LẦN ({@code mayRetry}).
     */
    private void begin(boolean mayRetry) {
        AuthRepository.Callback<StartedAiSession> callback = new AuthRepository.Callback<StartedAiSession>() {
            @Override
            public void onSuccess(StartedAiSession data) {
                onStarted(data);
            }

            @Override
            public void onError(String message) {
                failStart(message);
            }

            @Override
            public void onError(String code, String message) {
                if (mayRetry && "AI_SESSION_ACTIVE".equals(code)) {
                    endStaleSessionThenRetry();
                } else {
                    failStart(message);
                }
            }
        };
        if (resumeSessionId != null) {
            repository.resume(resumeSessionId, CORRECTION_IMMEDIATE, callback);
        } else {
            repository.start(scenarioId, CORRECTION_IMMEDIATE, callback);
        }
    }

    private void endStaleSessionThenRetry() {
        repository.sessions(null, 10, new AuthRepository.Callback<AiSessionPage>() {
            @Override
            public void onSuccess(AiSessionPage page) {
                AiSession active = null;
                if (page != null && page.items != null) {
                    for (AiSession s : page.items) {
                        if (s != null && ResumeCandidate.isActive(s)) {
                            active = s;
                            break;
                        }
                    }
                }
                if (active == null || active.id == null) {
                    failStart(getApplication().getString(R.string.practice_start_failed));
                    return;
                }
                repository.end(active.id, new AuthRepository.Callback<AiSession>() {
                    @Override
                    public void onSuccess(AiSession data) {
                        begin(false);
                    }

                    @Override
                    public void onError(String message) {
                        failStart(message);
                    }
                });
            }

            @Override
            public void onError(String message) {
                failStart(message);
            }
        });
    }

    private void onStarted(@NonNull StartedAiSession started) {
        if (started.session == null || started.session.id == null) {
            failStart(getApplication().getString(R.string.practice_start_failed));
            return;
        }
        tracker = new AiTurnTracker();
        state.status = Model.ACTIVE;
        state.sessionId = started.session.id;
        state.openingLine = started.openingLine;
        state.suggestedPhrases = started.suggestedPhrases == null ? Collections.emptyList() : started.suggestedPhrases;
        state.remainingToday = started.remainingToday;
        state.startedAtElapsed = SystemClock.elapsedRealtime();
        state.aiLine = started.openingLine == null ? "" : started.openingLine;
        if (resumeSessionId != null) {
            long startedAt = state.startedAtElapsed;
            state.startedAtElapsed = startedAt - rememberedSeconds(resumeSessionId) * 1000L;
            loadPrevious(resumeSessionId, startedAt, new ArrayList<>(), new ArrayList<>());
        }
        state.correctionEnabled = started.session.correctionMode == null || CORRECTION_IMMEDIATE.equals(started.session.correctionMode);
        publish();
        if (started.openingLine != null && !started.openingLine.trim().isEmpty()) {
            speak.setValue(new Event<>(started.openingLine));
        }
    }

    // ------------------------------------------------------------------ nối với buổi cũ

    /** Tải ngược chuỗi buổi cũ (mới đến cũ), rồi ghép thành một hội thoại và chạy tiếp đồng hồ. */
    private void loadPrevious(@NonNull String sessionId, long startedAt, @NonNull List<AiSession> chain, @NonNull List<AiTurn> turns) {
        repository.sessionDetail(sessionId, new AuthRepository.Callback<AiSessionDetail>() {
            @Override
            public void onSuccess(AiSessionDetail detail) {
                if (detail == null || detail.session == null) {
                    showPrevious(startedAt, chain, turns);
                    return;
                }
                chain.add(detail.session);
                if (detail.turns != null) {
                    turns.addAll(0, detail.turns);
                }
                if (detail.session.resumedFromId != null && chain.size() < MAX_CHAIN) {
                    loadPrevious(detail.session.resumedFromId, startedAt, chain, turns);
                } else {
                    showPrevious(startedAt, chain, turns);
                }
            }

            @Override
            public void onError(String errorMessage) {
                // buổi cũ hơn đã bị xóa, hoặc mất mạng: hiện phần đã tải được
                showPrevious(startedAt, chain, turns);
                if (chain.isEmpty()) {
                    message.setValue(new Event<>(errorMessage));
                }
            }
        });
    }

    private void showPrevious(long startedAt, @NonNull List<AiSession> chain, @NonNull List<AiTurn> turns) {
        if (chain.isEmpty()) {
            return;
        }
        state.startedAtElapsed = startedAt - ConversationHistory.secondsBefore(chain, this::rememberedSeconds) * 1000L;
        state.history.addAll(0, ConversationHistory.fromTurns(turns, state.openingLine));
        state.historyVersion++;
        publish();
    }

    private long rememberedSeconds(@Nullable String sessionId) {
        return sessionId == null ? 0L : clockPrefs().getLong(sessionId, 0L);
    }

    /** Ghi lại đồng hồ đang hiện (gọi khi rời màn và khi kết thúc buổi). */
    public void rememberClock() {
        if (state.sessionId != null && state.startedAtElapsed != 0L) {
            long seconds = Math.max(0L, (SystemClock.elapsedRealtime() - state.startedAtElapsed) / 1000L);
            clockPrefs().edit().putLong(state.sessionId, seconds).apply();
        }
    }

    private SharedPreferences clockPrefs() {
        return getApplication().getSharedPreferences(CLOCK_PREFS, Context.MODE_PRIVATE);
    }

    /** Sắp nói câu mới: đưa lượt vừa xong lên phần hội thoại đã qua. Gọi nhiều lần chỉ chuyển một lần. */
    public void archiveExchange() {
        if (state.waiting || state.reply.isEmpty() || state.lastUserText.isEmpty()) {
            return;
        }
        if (!state.aiLine.isEmpty()) {
            state.history.add(ConversationHistory.Entry.tutor(state.aiLine));
        }
        state.history.add(ConversationHistory.Entry.learner(state.lastUserText, state.correctionEnabled ? state.correction : null));
        state.aiLine = state.reply;
        state.reply = "";
        state.lastUserText = "";
        state.correction = null;
        state.historyVersion++;
        publish();
    }

    private void failStart(@NonNull String errorMessage) {
        state.status = Model.START_FAILED;
        state.startError = errorMessage;
        publish();
    }

    // ------------------------------------------------------------------ hội thoại

    /** Gửi lời người học đã xác nhận. Bỏ qua nếu đang chờ gia sư đáp. */
    public void say(@NonNull String text, @Nullable Float sttConfidence, double speakingSeconds) {
        String trimmed = text.trim();
        if (state.status != Model.ACTIVE || state.sessionId == null || state.waiting || trimmed.isEmpty()) {
            return;
        }
        String clientTurnId = UUID.randomUUID().toString();
        Double confidence = sttConfidence == null ? null : Double.valueOf(sttConfidence);
        // server nhận 0..600 giây; ngoài khoảng đó là lỗi đo, không được làm lượt bị từ chối
        double seconds = Math.max(0d, Math.min(600d, speakingSeconds));
        if (!realtime.sendAiSay(state.sessionId, trimmed, confidence, seconds, clientTurnId)) {
            realtime.ensureStarted();
            message.setValue(new Event<>(getApplication().getString(R.string.practice_not_connected)));
            return;
        }
        tracker.begin(clientTurnId);
        pendingClientTurnId = clientTurnId;
        sentencesThisTurn = 0;
        state.turnCount++;
        state.waiting = true;
        state.lastUserText = trimmed;
        state.reply = "";
        state.replyDone = false;
        state.correction = null;
        state.hints = Collections.emptyList();
        publish();
        armReplyTimeout(clientTurnId);
    }

    private void armReplyTimeout(@NonNull String clientTurnId) {
        cancelReplyTimeout();
        replyTimeout = () -> {
            if (state.waiting && clientTurnId.equals(pendingClientTurnId)) {
                if (state.sessionId != null) {
                    realtime.sendAiInterrupt(state.sessionId);
                }
                tracker.onRejected();
                state.waiting = false;
                publish();
                message.setValue(new Event<>(getApplication().getString(R.string.practice_reply_timeout)));
            }
        };
        handler.postDelayed(replyTimeout, REPLY_TIMEOUT_MS);
    }

    private void cancelReplyTimeout() {
        if (replyTimeout != null) {
            handler.removeCallbacks(replyTimeout);
            replyTimeout = null;
        }
    }

    /** Ngắt gia sư đang nghĩ hoặc đang đáp (lượt đang chờ bị hủy, người học nói lại được). */
    public void interrupt() {
        if (state.status == Model.ACTIVE && state.sessionId != null && state.waiting) {
            realtime.sendAiInterrupt(state.sessionId);
        }
    }

    /** "Tôi nên nói gì?". */
    public void requestHint() {
        if (state.status != Model.ACTIVE || state.sessionId == null || state.hintLoading || state.waiting) {
            return;
        }
        if (!realtime.sendAiHint(state.sessionId)) {
            realtime.ensureStarted();
            message.setValue(new Event<>(getApplication().getString(R.string.practice_not_connected)));
            return;
        }
        state.hintLoading = true;
        publish();
        if (hintTimeout != null) {
            handler.removeCallbacks(hintTimeout);
        }
        hintTimeout = () -> {
            if (state.hintLoading) {
                state.hintLoading = false;
                publish();
                message.setValue(new Event<>(getApplication().getString(R.string.practice_hint_failed)));
            }
        };
        handler.postDelayed(hintTimeout, HINT_TIMEOUT_MS);
    }

    public void clearHints() {
        if (!state.hints.isEmpty()) {
            state.hints = Collections.emptyList();
            publish();
        }
    }

    /** Kết thúc buổi: có lượt nói thì mở màn nhận xét, chưa có lượt nào thì thoát. Lỗi mạng thì báo và cho thử lại. */
    public void end() {
        if (state.status == Model.ENDING) {
            return;
        }
        String id = state.sessionId;
        if (state.status != Model.ACTIVE || id == null) {
            exit.setValue(new Event<>(true));
            return;
        }
        final int turns = state.turnCount;
        state.status = Model.ENDING;
        publish();
        repository.end(id, new AuthRepository.Callback<AiSession>() {
            @Override
            public void onSuccess(AiSession data) {
                finishEnding(id, turns);
            }

            @Override
            public void onError(String message) {
                state.status = Model.ACTIVE;
                publish();
                AiPracticeViewModel.this.message.setValue(new Event<>(message));
            }

            @Override
            public void onError(String code, String message) {
                if ("SESSION_NOT_ACTIVE".equals(code)) {
                    finishEnding(id, turns);       // đã kết thúc rồi (server hết giờ, hoặc bấm hai lần)
                } else {
                    onError(message);
                }
            }
        });
    }

    private void finishEnding(@NonNull String sessionId, int turns) {
        cancelReplyTimeout();
        rememberClock();
        if (turns > 0) {
            openResult.setValue(new Event<>(sessionId));
        } else if (resumeSessionId != null) {
            // Tiếp tục mà chưa nói câu nào: xóa buổi rỗng, nếu không server coi buổi cũ "đã được tiếp tục" và mất nút Tiếp tục.
            repository.deleteSession(sessionId, new AuthRepository.Callback<Void>() {
                @Override
                public void onSuccess(Void data) {
                    exit.setValue(new Event<>(true));
                }

                @Override
                public void onError(String errorMessage) {
                    exit.setValue(new Event<>(true));
                }
            });
        } else {
            exit.setValue(new Event<>(true));
        }
    }

    // ------------------------------------------------------------------ sự kiện từ server

    @Override
    public void onAiEvent(@NonNull AiEvent event) {
        if (state.sessionId == null || event.sessionId == null || !state.sessionId.equalsIgnoreCase(event.sessionId) || event.type == null) {
            return;
        }
        switch (event.type) {
            case "ACK":
                tracker.onAck(event);
                break;
            case "REPLY_SENTENCE": {
                String sentence = tracker.onSentence(event);
                if (sentence != null) {
                    sentencesThisTurn++;
                    state.reply = state.reply.isEmpty() ? sentence : state.reply + " " + sentence;
                    publish();
                    speak.setValue(new Event<>(sentence));
                }
                break;
            }
            case "REPLY_END":
                if (tracker.onEnd(event)) {
                    cancelReplyTimeout();
                    state.waiting = false;
                    state.replyDone = true;
                    if (event.text != null && !event.text.trim().isEmpty()) {
                        state.reply = event.text;
                        if (sentencesThisTurn == 0) {
                            speak.setValue(new Event<>(event.text));      // không nhận được câu nào ở giữa chừng: đọc cả lời đáp
                        }
                    }
                    attachCorrection();
                    publish();
                }
                break;
            case "CORRECTION":
                if (tracker.onCorrection(event) >= 0) {
                    attachCorrection();
                    publish();
                }
                break;
            case "HINT":
                if (hintTimeout != null) {
                    handler.removeCallbacks(hintTimeout);
                }
                state.hintLoading = false;
                state.hints = event.suggestions == null ? Collections.emptyList() : new ArrayList<>(event.suggestions);
                if (state.hints.isEmpty() && event.phrases != null) {
                    List<AiHintSuggestion> fromPhrases = new ArrayList<>();
                    for (String phrase : event.phrases) {
                        AiHintSuggestion s = new AiHintSuggestion();
                        s.text = phrase;
                        fromPhrases.add(s);
                    }
                    state.hints = fromPhrases;
                }
                publish();
                break;
            case "INTERRUPTED":
                if (tracker.onInterrupted(event)) {
                    cancelReplyTimeout();
                    state.waiting = false;
                    publish();
                }
                break;
            case "LIMIT_REACHED":
                cancelReplyTimeout();
                tracker.onRejected();
                state.waiting = false;
                state.limitReason = event.reason == null ? "MAX_TURNS" : event.reason;
                if (state.turnCount > 0) {
                    state.turnCount--;           // lượt vừa gửi không được nhận
                }
                publish();
                break;
            case "ERROR":
                if (tracker.onError(event)) {
                    cancelReplyTimeout();
                    state.waiting = false;
                    publish();
                    message.setValue(new Event<>(getApplication().getString(R.string.practice_ai_error)));
                }
                break;
            default:
                break;
        }
    }

    /** Lỗi khi gửi (kênh lỗi chung): lượt bị từ chối (ví dụ TURN_PENDING, SESSION_NOT_ACTIVE). */
    @Override
    public void onSendError(@NonNull WsError error) {
        String turnId = error.details == null ? null : error.details.get("clientTurnId");
        String sessionId = error.details == null ? null : error.details.get("sessionId");
        boolean ours = (turnId != null && turnId.equals(pendingClientTurnId) && state.waiting)
                || (sessionId != null && state.sessionId != null && state.sessionId.equalsIgnoreCase(sessionId));
        if (!ours) {
            return;
        }
        if (state.waiting && pendingClientTurnId != null && (turnId == null || turnId.equals(pendingClientTurnId))) {
            cancelReplyTimeout();
            tracker.onRejected();
            state.waiting = false;
            if (state.turnCount > 0) {
                state.turnCount--;
            }
        }
        if (state.hintLoading) {
            state.hintLoading = false;
        }
        publish();
        if (error.message != null && !error.message.trim().isEmpty()) {
            message.setValue(new Event<>(error.message));
        }
    }

    /** Nối lại sau khi mất mạng: nếu đang chờ mà đã quá lâu thì để bộ hẹn giờ lo; không cần làm gì thêm. */
    @Override
    public void onConnected() {
    }

    // ------------------------------------------------------------------ nội bộ

    /** Gắn thẻ sửa lỗi của lượt người học gần nhất (nếu đã đến) vào trạng thái hiển thị. */
    private void attachCorrection() {
        int turn = tracker.lastUserTurn();
        state.correction = turn < 0 ? null : tracker.correctionFor(turn);
    }

    private void publish() {
        model.setValue(state);
    }

    @Override
    protected void onCleared() {
        realtime.removeListener(this);
        handler.removeCallbacksAndMessages(null);
        super.onCleared();
    }
}

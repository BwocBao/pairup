package com.example.pairup.ai;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Đọc lời của gia sư AI bằng TTS có sẵn trên máy. {@link #speak} thay hàng đợi bằng một câu; {@link #enqueue} nối thêm câu (gia sư đáp từng câu,
 * câu nào xong là đọc ngay). {@link Listener#onDone} chỉ gọi khi CẢ HÀNG ĐỢI đã đọc xong; mọi callback chạy ở main thread.
 */
public final class AndroidTtsPlayer {

    public interface Listener {
        /** Bắt đầu đọc (dùng để chạy hiệu ứng vòng tròn quanh gia sư AI). */
        void onStart();

        void onDone();
    }

    private static final String ID_PREFIX = "pairup_practice_reply_";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final UtteranceTracker tracker = new UtteranceTracker();
    private final AtomicInteger counter = new AtomicInteger();
    private float rate;
    private TextToSpeech tts;
    private boolean ready;
    private boolean available;
    /** Câu xin đọc trước khi TTS khởi tạo xong (giữ đúng thứ tự). */
    private final List<String> pending = new ArrayList<>();
    private Listener listener;

    public AndroidTtsPlayer(@NonNull Context context, float rate) {
        this.rate = rate;
        this.tts = new TextToSpeech(context.getApplicationContext(), this::onInitialized);
    }

    public void setListener(@Nullable Listener listener) {
        this.listener = listener;
    }

    public boolean isAvailable() {
        return available;
    }

    /** Đã khởi tạo xong mà máy không có giọng đọc tiếng Anh (khác với "chưa khởi tạo xong"). */
    public boolean hasFailed() {
        return ready && !available;
    }

    /** Đổi tốc độ cho các câu đọc sau (dùng ở "Nghe thử": tốc độ đang chọn nhưng chưa lưu). */
    public void setRate(float rate) {
        this.rate = rate;
    }

    /** Đọc {@code text}, bỏ các câu đang đọc hoặc đang chờ. Chưa khởi tạo xong thì đợi rồi đọc sau. */
    public void speak(@NonNull String text) {
        submit(text, true);
    }

    /** Nối {@code text} vào cuối hàng đợi (không ngắt câu đang đọc). */
    public void enqueue(@NonNull String text) {
        submit(text, false);
    }

    private void submit(@NonNull String text, boolean flush) {
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return;
        }
        if (!ready) {
            if (flush) {
                pending.clear();
            }
            pending.add(trimmed);
            return;
        }
        if (!available || tts == null) {
            return;
        }
        String id = ID_PREFIX + counter.incrementAndGet();
        boolean started = tracker.begin(id, flush);
        tts.setSpeechRate(rate);
        tts.speak(trimmed, flush ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, null, id);
        if (started) {
            notifyStart();
        }
    }

    public void stop() {
        pending.clear();
        boolean had = tracker.clear();
        if (tts != null) {
            tts.stop();
        }
        if (had) {
            notifyDone();
        }
    }

    public void shutdown() {
        pending.clear();
        tracker.clear();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
        ready = false;
        available = false;
        listener = null;
    }

    private void onInitialized(int status) {
        if (tts == null) {
            return;
        }
        if (status != TextToSpeech.SUCCESS) {
            ready = true;
            available = false;
            return;
        }
        int languageResult = tts.setLanguage(Locale.US);
        available = languageResult != TextToSpeech.LANG_MISSING_DATA
                && languageResult != TextToSpeech.LANG_NOT_SUPPORTED;
        tts.setPitch(1f);
        tts.setSpeechRate(rate);
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String utteranceId) {
            }

            @Override
            public void onDone(String utteranceId) {
                finished(utteranceId);
            }

            @Override
            public void onError(String utteranceId) {
                finished(utteranceId);
            }

            @Override
            public void onError(String utteranceId, int errorCode) {
                finished(utteranceId);
            }

            @Override
            public void onStop(String utteranceId, boolean interrupted) {
                finished(utteranceId);
            }
        });
        ready = true;
        List<String> waiting = new ArrayList<>(pending);
        pending.clear();
        for (int i = 0; i < waiting.size(); i++) {
            submit(waiting.get(i), i == 0);
        }
    }

    private void finished(@Nullable String utteranceId) {
        if (utteranceId != null && tracker.finish(utteranceId)) {
            main.post(this::notifyDone);
        }
    }

    private void notifyStart() {
        main.post(() -> {
            Listener current = listener;
            if (current != null) {
                current.onStart();
            }
        });
    }

    private void notifyDone() {
        main.post(() -> {
            Listener current = listener;
            if (current != null) {
                current.onDone();
            }
        });
    }
}

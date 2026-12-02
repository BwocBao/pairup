package com.example.pairup.ai;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;

/**
 * Nhận dạng giọng nói tiếng Anh bằng SpeechRecognizer của máy, kiểu "patient" (kiên nhẫn).
 *
 * <p>SpeechRecognizer chỉ nghe được MỘT đoạn rồi tự đóng phiên khi gặp khoảng lặng, nên câu nói tự nhiên
 * như "let me get... uhh... coffee" rất dễ bị chốt ở "let me get". Lớp này coi mỗi phiên là một đoạn:
 * khi máy chốt đoạn sớm mà người học mới im chưa đủ lâu, nó nối đoạn vừa nhận vào câu đang có rồi mở
 * phiên mới, và chỉ trả {@link Callback#onFinal} khi:</p>
 *
 * <ul>
 *   <li>người học bấm dừng ({@link #stop()}), hoặc</li>
 *   <li>im lặng đủ lâu sau từ cuối cùng ({@code patienceMs} + độ trễ nhận dạng), hoặc</li>
 *   <li>một lượt nói đã dài quá {@link #MAX_UTTERANCE_MS}.</li>
 * </ul>
 *
 * <p>Trong lúc đó {@link Callback#onPartial} vẫn phát câu đã ghép để màn hình hiện chữ ngay khi nói, và
 * {@link Callback#onRmsChanged} vẫn phát mức âm lượng cho waveform.</p>
 */
public final class AndroidSpeechInput {

    public interface Callback {
        void onBeginning();

        void onRmsChanged(float rms);

        void onPartial(@NonNull String text);

        /** {@code confidence} 0..1 theo bộ nhận dạng của máy; null nếu máy không cho biết. */
        void onFinal(@NonNull String text, @Nullable Float confidence);

        void onError(int error);
    }

    /** Mặc định: im lặng 3 giây mới coi là nói xong (trước đây máy tự chốt sau ~1,2-1,8 giây). */
    public static final long DEFAULT_PATIENCE_MS = 3000L;

    /**
     * Cộng thêm vào patience trước khi chốt, bù cho độ trễ của bộ nhận dạng: máy thường trả chữ chậm
     * hơn tiếng nói ~1 giây, nên nếu chốt đúng 3 giây sẽ cắt mất đoạn vừa nói mà máy chưa kịp hiện.
     */
    private static final long PATIENCE_GRACE_MS = 1500L;

    /** Một lượt nói tối đa 60 giây, phòng khi máy không bao giờ tự chốt. */
    private static final long MAX_UTTERANCE_MS = 60_000L;
    /** Chờ một chút trước khi mở phiên mới để máy kịp đóng phiên cũ. */
    private static final long RESTART_DELAY_MS = 220L;
    /** Sau khi gọi stopListening() mà máy không trả kết quả, vẫn chốt câu hiện có sau chừng này. */
    private static final long STOP_FALLBACK_MS = 1500L;
    private static final int MAX_CONSECUTIVE_ERRORS = 3;

    private final Context context;
    private final Callback callback;
    private final long patienceMs;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private SpeechRecognizer recognizer;
    private boolean listening;
    private boolean cancelled;
    private boolean stopping;
    private boolean chunkOpen;
    private boolean delivered;
    private boolean patienceArmed;
    private String committed = "";
    private String partial = "";
    private Float confidence;
    private long lastTextMs;
    private long lastPartialMs;
    private int consecutiveErrors;

    public AndroidSpeechInput(@NonNull Context context, @NonNull Callback callback) {
        this(context, callback, DEFAULT_PATIENCE_MS);
    }

    public AndroidSpeechInput(@NonNull Context context, @NonNull Callback callback, long patienceMs) {
        this.context = context.getApplicationContext();
        this.callback = callback;
        this.patienceMs = Math.max(1200L, patienceMs);
    }

    public boolean isAvailable() {
        return SpeechRecognizer.isRecognitionAvailable(context);
    }

    public boolean isListening() {
        return listening;
    }

    public void start() {
        if (!isAvailable()) {
            callback.onError(SpeechRecognizer.ERROR_CLIENT);
            return;
        }
        handler.removeCallbacksAndMessages(null);
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context);
            recognizer.setRecognitionListener(new Listener());
        }
        listening = true;
        cancelled = false;
        stopping = false;
        delivered = false;
        chunkOpen = false;
        patienceArmed = false;
        committed = "";
        partial = "";
        confidence = null;
        consecutiveErrors = 0;
        lastTextMs = 0L;
        lastPartialMs = 0L;
        handler.postDelayed(capCheck, MAX_UTTERANCE_MS);
        startChunk();
    }

    /** Người học bấm dừng: chốt ngay câu đang có, không chờ hết patience. */
    public void stop() {
        if (!listening) {
            return;
        }
        stopping = true;
        handler.removeCallbacks(patienceCheck);
        handler.removeCallbacks(restartRunnable);
        if (chunkOpen && recognizer != null) {
            recognizer.stopListening();
            handler.postDelayed(stopFallback, STOP_FALLBACK_MS);
        } else {
            deliver();
        }
    }

    /** Huỷ ngay, không chờ kết quả và không trả câu nào. */
    public void cancel() {
        listening = false;
        cancelled = true;
        stopping = false;
        chunkOpen = false;
        handler.removeCallbacksAndMessages(null);
        if (recognizer != null) {
            recognizer.cancel();
        }
        resetText();
    }

    public void destroy() {
        listening = false;
        cancelled = true;
        stopping = false;
        chunkOpen = false;
        handler.removeCallbacksAndMessages(null);
        if (recognizer != null) {
            recognizer.destroy();
            recognizer = null;
        }
        resetText();
    }

    // ------------------------------------------------------------------ các đoạn nhận dạng

    private void startChunk() {
        if (!listening || cancelled || stopping || delivered) {
            return;
        }
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US");
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.getPackageName());
        // Máy chỉ coi là "hết câu" muộn hơn patience của mình, để mình quyết định thay máy.
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                patienceMs + 700L);
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                patienceMs);
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1000L);
        try {
            recognizer.startListening(intent);
            chunkOpen = true;
        } catch (RuntimeException e) {
            fatal(SpeechRecognizer.ERROR_CLIENT);
        }
    }

    private final Runnable restartRunnable = new Runnable() {
        @Override
        public void run() {
            if (!listening || cancelled || stopping || delivered) {
                return;
            }
            if (shouldFinish()) {
                deliver();
                return;
            }
            startChunk();
        }
    };

    private final Runnable patienceCheck = new Runnable() {
        @Override
        public void run() {
            if (!listening || cancelled || stopping || delivered) {
                return;
            }
            if (lastTextMs == 0L) {
                // Chưa có chữ nào: cứ nghe tiếp (có trần 60 giây), tránh báo lỗi khi người học đang lấy hơi.
                handler.postDelayed(this, 500L);
                return;
            }
            if (shouldFinish()) {
                finishByPatience();
                return;
            }
            handler.postDelayed(this, 250L);
        }
    };

    private final Runnable capCheck = new Runnable() {
        @Override
        public void run() {
            if (!listening || delivered) {
                return;
            }
            stopping = true;
            handler.removeCallbacks(patienceCheck);
            handler.removeCallbacks(restartRunnable);
            if (chunkOpen && recognizer != null) {
                recognizer.stopListening();
                handler.postDelayed(stopFallback, STOP_FALLBACK_MS);
            } else {
                deliver();
            }
        }
    };

    private final Runnable stopFallback = new Runnable() {
        @Override
        public void run() {
            if (!delivered) {
                deliver();
            }
        }
    };

    /**
     * Đã im đủ lâu chưa? Tính từ lần cuối câu được nhận ra (partial hoặc kết quả của máy), cộng thêm
     * {@link #PATIENCE_GRACE_MS} để bù độ trễ của bộ nhận dạng.
     */
    private boolean shouldFinish() {
        if (!hasText() || lastTextMs == 0L) {
            return false;
        }
        return SystemClock.elapsedRealtime() - lastTextMs >= patienceMs + PATIENCE_GRACE_MS;
    }

    private void finishByPatience() {
        if (!listening || delivered) {
            return;
        }
        if (chunkOpen && recognizer != null) {
            stopping = true;
            recognizer.stopListening();
            handler.postDelayed(stopFallback, STOP_FALLBACK_MS);
        } else {
            deliver();
        }
    }

    private void armPatience() {
        if (patienceArmed) {
            return;
        }
        patienceArmed = true;
        handler.postDelayed(patienceCheck, patienceMs + 30L);
    }

    private boolean hasText() {
        return !TranscriptMerger.append(committed, partial).isEmpty();
    }

    @NonNull
    private String merged() {
        return TranscriptMerger.append(committed, partial);
    }

    private void deliver() {
        if (delivered) {
            return;
        }
        delivered = true;
        listening = false;
        stopping = false;
        chunkOpen = false;
        patienceArmed = false;
        handler.removeCallbacksAndMessages(null);
        String text = merged().trim();
        Float lastConfidence = confidence;
        resetText();
        callback.onFinal(text, lastConfidence);
    }

    private void fatal(int error) {
        if (delivered) {
            return;
        }
        delivered = true;
        listening = false;
        stopping = false;
        chunkOpen = false;
        patienceArmed = false;
        handler.removeCallbacksAndMessages(null);
        resetText();
        callback.onError(error);
    }

    private void resetText() {
        committed = "";
        partial = "";
        confidence = null;
        lastTextMs = 0L;
        lastPartialMs = 0L;
        consecutiveErrors = 0;
    }

    private void restartSoon(long delayMs) {
        handler.removeCallbacks(restartRunnable);
        handler.postDelayed(restartRunnable, delayMs);
    }

    private final class Listener implements RecognitionListener {
        @Override
        public void onReadyForSpeech(Bundle params) {
            callback.onBeginning();
        }

        @Override
        public void onBeginningOfSpeech() {
        }

        @Override
        public void onRmsChanged(float rmsdB) {
            if (!listening || cancelled || delivered) {
                return;
            }
            callback.onRmsChanged(rmsdB);
        }

        @Override
        public void onBufferReceived(byte[] buffer) {
        }

        @Override
        public void onEndOfSpeech() {
        }

        @Override
        public void onError(int error) {
            chunkOpen = false;
            if (!listening || cancelled || delivered) {
                return;
            }
            if (stopping) {
                deliver();
                return;
            }
            if (error == SpeechRecognizer.ERROR_NO_MATCH
                    || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                // Máy chốt đoạn vì khoảng lặng, nhưng mình còn kiên nhẫn hơn: nghe tiếp.
                consecutiveErrors = 0;
                if (shouldFinish()) {
                    deliver();
                } else {
                    restartSoon(RESTART_DELAY_MS);
                }
                return;
            }
            consecutiveErrors++;
            if (consecutiveErrors >= MAX_CONSECUTIVE_ERRORS) {
                fatal(error);
                return;
            }
            restartSoon(error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                    ? 500L
                    : RESTART_DELAY_MS);
        }

        @Override
        public void onResults(Bundle results) {
            chunkOpen = false;
            if (!listening || cancelled || delivered) {
                return;
            }
            ArrayList<String> matches = results == null
                    ? null
                    : results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            String text = matches == null || matches.isEmpty() ? "" : matches.get(0);
            if (text != null && !text.trim().isEmpty()) {
                committed = TranscriptMerger.append(committed, text);
                partial = "";
                consecutiveErrors = 0;
                // Đo patience từ lúc từ cuối được nhận ra, không phải lúc máy trả kết quả (máy trả
                // chậm ~1,8 giây sau khi người học im), để không phải chờ thêm lần nữa.
                lastTextMs = lastPartialMs > 0L ? lastPartialMs : SystemClock.elapsedRealtime();
                armPatience();
                float[] scores = results.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES);
                if (scores != null && scores.length > 0 && scores[0] >= 0f && scores[0] <= 1f) {
                    confidence = scores[0];
                }
            }
            if (stopping) {
                deliver();
                return;
            }
            if (shouldFinish()) {
                deliver();
                return;
            }
            restartSoon(RESTART_DELAY_MS);
        }

        @Override
        public void onPartialResults(Bundle partialResults) {
            if (!listening || cancelled || delivered) {
                return;
            }
            ArrayList<String> matches = partialResults == null
                    ? null
                    : partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            if (matches == null || matches.isEmpty()) {
                return;
            }
            String text = matches.get(0);
            if (text == null || text.trim().isEmpty()) {
                return;
            }
            partial = text;
            if (!stopping) {
                long now = SystemClock.elapsedRealtime();
                lastTextMs = now;
                lastPartialMs = now;
                armPatience();
            }
            callback.onPartial(merged());
        }

        @Override
        public void onEvent(int eventType, Bundle params) {
        }
    }
}

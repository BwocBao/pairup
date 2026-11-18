package com.example.pairup.ai;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;

/**
 * Nhận dạng giọng nói tiếng Anh bằng SpeechRecognizer của máy.
 *
 * <p>Dùng partial results để hiện chữ ngay khi người học đang nói, và onRmsChanged để vẽ
 * sóng âm. Không thể mở AudioRecord/Visualizer song song với SpeechRecognizer nên mức âm
 * lượng lấy trực tiếp từ đây.</p>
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

    private final Context context;
    private final Callback callback;
    private SpeechRecognizer recognizer;
    private boolean listening;

    public AndroidSpeechInput(@NonNull Context context, @NonNull Callback callback) {
        this.context = context.getApplicationContext();
        this.callback = callback;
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
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context);
            recognizer.setRecognitionListener(new Listener());
        }
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US");
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.getPackageName());
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L);
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L);
        recognizer.startListening(intent);
        listening = true;
    }

    /** Kết thúc câu nói, chờ kết quả cuối cùng. */
    public void stop() {
        if (recognizer != null && listening) {
            recognizer.stopListening();
        }
    }

    /** Huỷ ngay, không chờ kết quả. */
    public void cancel() {
        listening = false;
        if (recognizer != null) {
            recognizer.cancel();
        }
    }

    public void destroy() {
        listening = false;
        if (recognizer != null) {
            recognizer.destroy();
            recognizer = null;
        }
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
            listening = false;
            callback.onError(error);
        }

        @Override
        public void onResults(Bundle results) {
            listening = false;
            ArrayList<String> matches = results == null
                    ? null
                    : results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            String text = matches == null || matches.isEmpty() ? "" : matches.get(0);
            float[] scores = results == null ? null : results.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES);
            Float confidence = scores != null && scores.length > 0 && scores[0] >= 0f && scores[0] <= 1f ? scores[0] : null;
            callback.onFinal(text == null ? "" : text, confidence);
        }

        @Override
        public void onPartialResults(Bundle partialResults) {
            ArrayList<String> matches = partialResults == null
                    ? null
                    : partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            if (matches != null && !matches.isEmpty()) {
                String text = matches.get(0);
                if (text != null && !text.trim().isEmpty()) {
                    callback.onPartial(text);
                }
            }
        }

        @Override
        public void onEvent(int eventType, Bundle params) {
        }
    }
}

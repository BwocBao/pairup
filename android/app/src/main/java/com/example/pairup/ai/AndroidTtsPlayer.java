package com.example.pairup.ai;

import android.content.Context;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/** Đọc câu của gia sư AI bằng TTS có sẵn trên máy. */
public final class AndroidTtsPlayer {

    public interface Listener {
        /** Bắt đầu đọc (dùng để chạy hiệu ứng vòng tròn quanh gia sư AI). */
        void onStart();

        void onDone();
    }

    private static final String UTTERANCE_ID = "pairup_practice_reply";

    private final float rate;
    private TextToSpeech tts;
    private boolean ready;
    private boolean available;
    private String pendingText;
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

    /** Đọc {@code text}; nếu TTS chưa khởi tạo xong thì đợi rồi đọc sau. */
    public void speak(@NonNull String text) {
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return;
        }
        if (!ready) {
            pendingText = trimmed;
            return;
        }
        if (!available) {
            return;
        }
        tts.setSpeechRate(rate);
        tts.speak(trimmed, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID);
        notifyStart();
    }

    public void stop() {
        pendingText = null;
        if (tts != null) {
            tts.stop();
        }
        notifyDone();
    }

    public void shutdown() {
        pendingText = null;
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
        ready = false;
        available = false;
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
                if (UTTERANCE_ID.equals(utteranceId)) {
                    notifyDone();
                }
            }

            @Override
            public void onError(String utteranceId) {
                notifyDone();
            }

            @Override
            public void onError(String utteranceId, int errorCode) {
                notifyDone();
            }

            @Override
            public void onStop(String utteranceId, boolean interrupted) {
                notifyDone();
            }
        });
        ready = true;
        if (pendingText != null) {
            String text = pendingText;
            pendingText = null;
            speak(text);
        }
    }

    private void notifyStart() {
        Listener current = listener;
        if (current != null) {
            current.onStart();
        }
    }

    private void notifyDone() {
        Listener current = listener;
        if (current != null) {
            current.onDone();
        }
    }
}

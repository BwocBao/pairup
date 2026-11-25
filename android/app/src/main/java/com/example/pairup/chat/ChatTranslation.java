package com.example.pairup.chat;

import android.text.TextUtils;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.languageid.IdentifiedLanguage;
import com.google.mlkit.nl.languageid.LanguageIdentification;
import com.google.mlkit.nl.languageid.LanguageIdentifier;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Dịch tin nhắn sang tiếng Việt ngay trên máy bằng ML Kit (không qua backend, không cần API key).
 *
 * <p>Trước khi dịch phải biết ngôn ngữ nguồn nên lớp này nhận diện ngôn ngữ bằng Language Identification:
 * tin là tiếng Việt, không nhận ra, hoặc ngôn ngữ chưa được ML Kit hỗ trợ thì trả về {@code null} và giao diện
 * không hiện hành "Dịch". Bộ dịch của từng ngôn ngữ nguồn được tải về một lần (khoảng vài chục MB) rồi dùng offline.</p>
 *
 * <p>Mọi thứ được nhớ theo nội dung tin: nhận diện ngôn ngữ và bản dịch đều nằm trong {@link LruCache}, nên cuộn đi
 * cuộn lại hay dựng lại danh sách không gọi lại ML Kit. Tin giống hệt nhau ở nhiều dòng cũng chỉ dịch một lần.
 * Callback chạy trên luồng chính (ML Kit mặc định trả về main thread), trừ lần lấy từ cache là gọi ngay lập tức.</p>
 */
public final class ChatTranslation {

    /** Ngôn ngữ nguồn dịch được sang tiếng Việt; {@code null} nghĩa là không cần/không dịch được. */
    public interface SourceCallback {
        void onSource(@Nullable String sourceLanguage);
    }

    /** {@code text} là bản dịch tiếng Việt, {@code null} khi không dịch được (mất mạng, chưa tải được bộ dịch...). */
    public interface Callback {
        void onDone(@Nullable String text);
    }

    /** Độ tin cậy tối thiểu của Language Identification; dưới mức này coi như không nhận ra ngôn ngữ. */
    private static final float MIN_CONFIDENCE = 0.5f;
    private static final int CACHE_SIZE = 200;

    private static final ChatTranslation INSTANCE = new ChatTranslation();

    @NonNull
    public static ChatTranslation get() {
        return INSTANCE;
    }

    private final LanguageIdentifier languageIdentifier = LanguageIdentification.getClient();
    /** Nội dung tin -> ngôn ngữ nguồn; chuỗi rỗng nghĩa là đã hỏi nhưng không dịch được. */
    private final LruCache<String, String> sources = new LruCache<String, String>(CACHE_SIZE) {
        @Override
        protected int sizeOf(@NonNull String key, @NonNull String value) {
            return 1;
        }
    };
    /** Nội dung tin -> bản dịch tiếng Việt. */
    private final LruCache<String, String> translations = new LruCache<String, String>(CACHE_SIZE) {
        @Override
        protected int sizeOf(@NonNull String key, @NonNull String value) {
            return 1;
        }
    };
    /** Tin đang nhận diện ngôn ngữ: gộp nhiều chỗ hỏi cùng lúc thành một lần gọi. */
    private final Map<String, List<SourceCallback>> sourceWaiters = new HashMap<>();
    /** Tin đang dịch: gộp nhiều chỗ hỏi cùng lúc thành một lần gọi. */
    private final Map<String, List<Callback>> translationWaiters = new HashMap<>();
    /** Bộ dịch theo ngôn ngữ nguồn; giữ lại để không phải tạo lại (mỗi bộ giữ model trong bộ nhớ). */
    private final Map<String, Translator> translators = new HashMap<>();
    /** Ngôn ngữ nguồn đã tải xong model, khỏi gọi downloadModelIfNeeded mỗi lần dịch. */
    private final Set<String> downloaded = new HashSet<>();

    private ChatTranslation() {
    }

    /**
     * Ngôn ngữ nguồn để dịch tin này sang tiếng Việt, hoặc {@code null} nếu không cần hiện hành "Dịch"
     * (tin tiếng Việt, không nhận ra ngôn ngữ, hoặc ML Kit không hỗ trợ).
     */
    public void sourceLanguage(@NonNull String text, @NonNull SourceCallback callback) {
        String cached = sources.get(text);
        if (cached != null) {
            callback.onSource(cached.isEmpty() ? null : cached);
            return;
        }
        List<SourceCallback> waiting = sourceWaiters.get(text);
        if (waiting != null) {
            waiting.add(callback);
            return;
        }
        waiting = new ArrayList<>();
        waiting.add(callback);
        sourceWaiters.put(text, waiting);

        languageIdentifier.identifyPossibleLanguages(text)
                .addOnSuccessListener(languages -> {
                    String source = pickSource(languages);
                    // Chỉ nhớ khi nhận diện xong; lỗi tạm thời thì lần sau còn thử lại được.
                    sources.put(text, source == null ? "" : source);
                    finishSources(text, source);
                })
                .addOnFailureListener(e -> finishSources(text, null));
    }

    /** Dịch tin sang tiếng Việt; tự nhận diện ngôn ngữ nguồn và tải bộ dịch nếu chưa có. */
    public void translate(@NonNull String text, @NonNull Callback callback) {
        String cached = translations.get(text);
        if (cached != null) {
            callback.onDone(cached);
            return;
        }
        List<Callback> waiting = translationWaiters.get(text);
        if (waiting != null) {
            waiting.add(callback);
            return;
        }
        waiting = new ArrayList<>();
        waiting.add(callback);
        translationWaiters.put(text, waiting);

        sourceLanguage(text, source -> {
            if (source == null) {
                finishTranslations(text, null);
            } else {
                translateWith(text, source);
            }
        });
    }

    /**
     * Dịch một câu ĐÃ BIẾT là tiếng Anh (lời gia sư AI). Bỏ bước nhận diện ngôn ngữ vì câu ngắn như "Sure!" dễ bị coi là không nhận ra.
     * Dùng chung bộ nhớ đệm và bộ dịch với tin nhắn.
     */
    public void translateEnglish(@NonNull String text, @NonNull Callback callback) {
        String cached = translations.get(text);
        if (cached != null) {
            callback.onDone(cached);
            return;
        }
        List<Callback> waiting = translationWaiters.get(text);
        if (waiting != null) {
            waiting.add(callback);
            return;
        }
        waiting = new ArrayList<>();
        waiting.add(callback);
        translationWaiters.put(text, waiting);
        translateWith(text, TranslateLanguage.ENGLISH);
    }

    /** Chọn ngôn ngữ chắc chắn nhất trong kết quả nhận diện, bỏ qua tiếng Việt và ngôn ngữ ML Kit chưa hỗ trợ. */
    @Nullable
    private static String pickSource(@Nullable List<IdentifiedLanguage> languages) {
        if (languages == null || languages.isEmpty()) {
            return null;
        }
        IdentifiedLanguage best = languages.get(0);
        if (best.getConfidence() < MIN_CONFIDENCE) {
            return null;
        }
        String tag = best.getLanguageTag();
        if (TextUtils.isEmpty(tag) || "und".equals(tag)) {
            return null;
        }
        String source = TranslateLanguage.fromLanguageTag(tag);
        if (source == null || TranslateLanguage.VIETNAMESE.equals(source)) {
            return null;
        }
        return source;
    }

    private void translateWith(@NonNull String text, @NonNull String source) {
        Translator translator = translatorFor(source);
        if (downloaded.contains(source)) {
            runTranslation(translator, text);
            return;
        }
        // Không ràng buộc mạng: máy đang dùng dữ liệu di động vẫn tải được bộ dịch.
        translator.downloadModelIfNeeded(new DownloadConditions.Builder().build())
                .addOnSuccessListener(unused -> {
                    downloaded.add(source);
                    runTranslation(translator, text);
                })
                .addOnFailureListener(e -> finishTranslations(text, null));
    }

    private void runTranslation(@NonNull Translator translator, @NonNull String text) {
        translator.translate(text)
                .addOnSuccessListener(result -> {
                    translations.put(text, result);
                    finishTranslations(text, result);
                })
                .addOnFailureListener(e -> finishTranslations(text, null));
    }

    @NonNull
    private Translator translatorFor(@NonNull String source) {
        Translator translator = translators.get(source);
        if (translator == null) {
            translator = Translation.getClient(new TranslatorOptions.Builder()
                    .setSourceLanguage(source)
                    .setTargetLanguage(TranslateLanguage.VIETNAMESE)
                    .build());
            translators.put(source, translator);
        }
        return translator;
    }

    private void finishSources(@NonNull String text, @Nullable String source) {
        List<SourceCallback> waiting = sourceWaiters.remove(text);
        if (waiting == null) {
            return;
        }
        for (SourceCallback callback : waiting) {
            callback.onSource(source);
        }
    }

    private void finishTranslations(@NonNull String text, @Nullable String result) {
        List<Callback> waiting = translationWaiters.remove(text);
        if (waiting == null) {
            return;
        }
        for (Callback callback : waiting) {
            callback.onDone(result);
        }
    }
}

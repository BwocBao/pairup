package com.example.pairup.ai;

import androidx.annotation.NonNull;

/**
 * Kết quả bài xếp trình độ. Hiện là dữ liệu giả lập đúng theo Figma 417:2689; khi có backend,
 * chỉ cần thay {@link #fake()} bằng dữ liệu trả về từ API.
 */
public final class LevelTestResult {

    private final String level;
    private final int pronunciation;
    private final int grammar;
    private final int vocabulary;

    public LevelTestResult(@NonNull String level, int pronunciation, int grammar, int vocabulary) {
        this.level = level;
        this.pronunciation = clamp(pronunciation);
        this.grammar = clamp(grammar);
        this.vocabulary = clamp(vocabulary);
    }

    /** Dữ liệu mẫu: B1 - phát âm 78%, ngữ pháp 62%, từ vựng 70% (Figma 417:2689). */
    @NonNull
    public static LevelTestResult fake() {
        return new LevelTestResult("B1", 78, 62, 70);
    }

    @NonNull
    public String getLevel() {
        return level;
    }

    public int getPronunciation() {
        return pronunciation;
    }

    public int getGrammar() {
        return grammar;
    }

    public int getVocabulary() {
        return vocabulary;
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(value, 100));
    }
}

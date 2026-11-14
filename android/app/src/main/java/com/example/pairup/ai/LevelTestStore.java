package com.example.pairup.ai;

import androidx.annotation.NonNull;

/** Giữ kết quả xếp trình độ gần nhất trong bộ nhớ (chưa có backend). */
public final class LevelTestStore {

    private static volatile LevelTestResult last;

    private LevelTestStore() {
    }

    public static void save(@NonNull LevelTestResult result) {
        last = result;
    }

    @NonNull
    public static LevelTestResult last() {
        LevelTestResult current = last;
        return current == null ? LevelTestResult.fake() : current;
    }
}

package com.example.pairup.match;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Tên hiển thị của chủ đề ghép cặp theo MÃ của server (TECH, TRAVEL, WORK, MOVIES, MUSIC, FOOD, SPORTS, STUDY, HEALTH, GAMES): tên tiếng Việt nằm trong
 * {@code strings.xml} dưới dạng {@code match_topic_<MÃ>}. Mã lạ (server thêm chủ đề mới mà app chưa cập nhật) thì hiện chính mã.
 */
final class MatchTopicNames {

    private MatchTopicNames() {
    }

    /** Tên hiển thị của chủ đề {@code code}; null nếu {@code code} là null hoặc rỗng. */
    @Nullable
    static String nameOf(@NonNull Context context, @Nullable String code) {
        if (code == null || code.isEmpty()) {
            return null;
        }
        int id = context.getResources().getIdentifier("match_topic_" + code, "string", context.getPackageName());
        return id == 0 ? code : context.getString(id);
    }
}

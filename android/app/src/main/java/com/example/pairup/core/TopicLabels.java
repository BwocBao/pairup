package com.example.pairup.core;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * Tên tiếng Việt của mã chủ đề server dùng (TECH, TRAVEL, ...), khớp với {@code MatchTopics} ở backend. Màn Lịch sử cần tên từ mã (server chỉ trả mã trong lịch sử),
 * còn danh sách để CHỌN thì lấy từ {@code GET /api/topics} (có sẵn tên). Mã lạ (server thêm chủ đề mới mà app chưa cập nhật) thì hiện chính mã đó chứ không để trống.
 */
public final class TopicLabels {

    private static final Map<String, String> NAMES = new HashMap<>();

    static {
        NAMES.put("TECH", "Công nghệ");
        NAMES.put("TRAVEL", "Du lịch");
        NAMES.put("WORK", "Công việc");
        NAMES.put("MOVIES", "Phim ảnh");
        NAMES.put("MUSIC", "Âm nhạc");
        NAMES.put("FOOD", "Ẩm thực");
        NAMES.put("SPORTS", "Thể thao");
        NAMES.put("STUDY", "Học tập");
        NAMES.put("HEALTH", "Sức khỏe");
        NAMES.put("GAMES", "Trò chơi");
    }

    private TopicLabels() {
    }

    /** Tên tiếng Việt, hoặc chính mã nếu chưa biết; chuỗi rỗng nếu {@code code} null hoặc rỗng (buổi không có chủ đề trùng). */
    @NonNull
    public static String nameOf(@Nullable String code) {
        if (code == null || code.isEmpty()) {
            return "";
        }
        String name = NAMES.get(code);
        return name != null ? name : code;
    }
}

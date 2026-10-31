package com.pairup.match.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Danh sách CHỦ ĐỀ muốn nói ở màn "Luyện với người" (cố định trong code; thêm chủ đề thì thêm vào đây).
 * Mã (khóa) lưu trong cài đặt và hàng đợi; tên tiếng Việt chỉ để hiển thị.
 */
public final class MatchTopics {

    /** Mã chủ đề -> tên hiển thị, giữ thứ tự khai báo. */
    private static final Map<String, String> ALL = new LinkedHashMap<>();

    static {
        ALL.put("TECH", "Công nghệ");
        ALL.put("TRAVEL", "Du lịch");
        ALL.put("WORK", "Công việc");
        ALL.put("MOVIES", "Phim ảnh");
        ALL.put("MUSIC", "Âm nhạc");
        ALL.put("FOOD", "Ẩm thực");
        ALL.put("SPORTS", "Thể thao");
        ALL.put("STUDY", "Học tập");
        ALL.put("HEALTH", "Sức khỏe");
        ALL.put("GAMES", "Trò chơi");
    }

    /** Tối đa bấy nhiêu chủ đề mỗi lần chọn. */
    public static final int MAX_PER_USER = 5;

    private MatchTopics() {
    }

    public static Map<String, String> all() {
        return java.util.Collections.unmodifiableMap(ALL);
    }

    public static boolean isKnown(String code) {
        return code != null && ALL.containsKey(code);
    }

    /** Chủ đề đầu tiên (theo thứ tự của {@code mine}) mà hai bên cùng chọn; không có thì null. */
    public static String firstCommon(List<String> mine, List<String> theirs) {
        if (mine == null || theirs == null) {
            return null;
        }
        for (String topic : mine) {
            if (theirs.contains(topic)) {
                return topic;
            }
        }
        return null;
    }
}

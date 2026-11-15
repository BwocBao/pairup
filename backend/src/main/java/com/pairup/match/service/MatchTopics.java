package com.pairup.match.service;

import java.util.List;

/**
 * Quy tắc thuần về CHỦ ĐỀ muốn nói ở màn "Luyện với người". Danh sách chủ đề nằm trong bảng {@code match_topic} (admin quản lý trên web admin), đọc qua
 * {@link MatchTopicService}; ở đây chỉ còn giới hạn chọn và cách tìm chủ đề chung của hai người.
 */
public final class MatchTopics {

    /** Tối đa bấy nhiêu chủ đề mỗi lần chọn. */
    public static final int MAX_PER_USER = 5;

    private MatchTopics() {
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

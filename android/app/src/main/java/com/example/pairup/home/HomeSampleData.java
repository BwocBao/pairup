package com.example.pairup.home;

import androidx.annotation.NonNull;

import com.example.pairup.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Dữ liệu mẫu cho tab Trang chủ và màn Mục tiêu hôm nay.
 *
 * <p>Chỉ còn danh sách CHỦ ĐỀ gợi ý (cố định theo Figma) cho tới khi có gia sư AI (Module 4). Tiến độ mục tiêu, chuỗi ngày và các buổi đã
 * luyện đã lấy từ server qua {@code GoalViewModel}.</p>
 */
public final class HomeSampleData {

    private HomeSampleData() {
    }

    /** 5 chủ đề đúng thứ tự trong Figma; aiMinutes là số phút luyện với gia sư AI. */
    @NonNull
    public static List<HomeTopic> topics() {
        List<HomeTopic> items = new ArrayList<>();
        items.add(new HomeTopic("Ordering food", "5-10 minutes",
                HomeTopic.Level.EASY, R.drawable.img_home_topic_food, 2));
        items.add(new HomeTopic("Giving Directions", "2-3 minutes",
                HomeTopic.Level.EASY, R.drawable.img_home_topic_directions, 1));
        items.add(new HomeTopic("Interview", "10-15 minutes",
                HomeTopic.Level.MEDIUM, R.drawable.img_home_topic_interview, 1));
        items.add(new HomeTopic("Shopping", "10-15 minutes",
                HomeTopic.Level.MEDIUM, R.drawable.img_home_topic_shopping, 0));
        items.add(new HomeTopic("Environmental issue", "15-20 minutes",
                HomeTopic.Level.HARD, R.drawable.img_home_topic_environment, 0));
        return items;
    }
}

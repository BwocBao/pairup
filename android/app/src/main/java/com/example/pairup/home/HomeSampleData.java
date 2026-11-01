package com.example.pairup.home;

import androidx.annotation.NonNull;

import com.example.pairup.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Dữ liệu mẫu cho tab Trang chủ và màn Mục tiêu hôm nay.
 *
 * <p>Chỉ là số liệu minh hoạ theo Figma (mục tiêu 10 phút, đã luyện 7 phút,
 * chuỗi 12 ngày). TODO: thay bằng API tiến độ học tập khi backend sẵn sàng.</p>
 */
final class HomeSampleData {

    private HomeSampleData() {
    }

    static final int DAILY_TARGET_MINUTES = 10;
    static final int PRACTICED_MINUTES = 7;
    static final int STREAK_DAYS = 12;
    static final int STREAK_RECORD_DAYS = 15;
    static final int ONLINE_FRIENDS = 3;

    static final String GOAL_LABELS = "Giao tiếp, Công việc";
    static final String LAST_AI_TOPIC = "Gọi món ở nhà hàng";
    static final String LAST_AI_TIME = "20:45";

    /** Một người đã luyện cùng hôm nay: chỉ tên, giờ và số phút (không có chủ đề). */
    static final class PersonSession {
        final String name;
        final String time;
        final int minutes;

        PersonSession(@NonNull String name, @NonNull String time, int minutes) {
            this.name = name;
            this.time = time;
            this.minutes = minutes;
        }
    }

    /** 5 chủ đề đúng thứ tự trong Figma; aiMinutes là số phút luyện với gia sư AI. */
    @NonNull
    static List<HomeTopic> topics() {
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

    /** Tổng số phút đã luyện với gia sư AI hôm nay. */
    static int aiMinutesTotal() {
        int total = 0;
        for (HomeTopic topic : topics()) {
            total += topic.getAiMinutes();
        }
        return total;
    }

    /** Các buổi luyện với người hôm nay, mới nhất trước. */
    @NonNull
    static List<PersonSession> peopleSessions() {
        List<PersonSession> items = new ArrayList<>();
        items.add(new PersonSession("Linh", "18:40", 2));
        items.add(new PersonSession("Huy", "18:05", 1));
        return items;
    }

    /** Tổng số phút đã luyện với người hôm nay. */
    static int peopleMinutesTotal() {
        int total = 0;
        for (PersonSession session : peopleSessions()) {
            total += session.minutes;
        }
        return total;
    }
}

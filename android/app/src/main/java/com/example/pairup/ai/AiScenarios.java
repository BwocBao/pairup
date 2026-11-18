package com.example.pairup.ai;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.R;
import com.example.pairup.home.HomeTopic;
import com.example.pairup.network.ApiModels.AiScenario;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chủ đề luyện với gia sư AI lấy từ server: bộ nhớ đệm theo mã chủ đề (để màn chi tiết mở ngay mà không phải gọi lại) và các hàm đổi
 * {@link AiScenario} sang dữ liệu hiển thị. Phần đổi là hàm thuần, có test ({@code AiScenariosTest}).
 */
public final class AiScenarios {

    private static final Map<String, AiScenario> CACHE = new ConcurrentHashMap<>();

    private AiScenarios() {
    }

    /** Nhớ các chủ đề vừa tải (ghi đè chủ đề cùng mã). */
    public static void remember(@Nullable Collection<AiScenario> scenarios) {
        if (scenarios == null) {
            return;
        }
        for (AiScenario scenario : scenarios) {
            if (scenario != null && scenario.id != null) {
                CACHE.put(scenario.id, scenario);
            }
        }
    }

    @Nullable
    public static AiScenario find(@Nullable String id) {
        return id == null ? null : CACHE.get(id);
    }

    /** Dùng cho test. */
    static void clear() {
        CACHE.clear();
    }

    /** A1, A2 là EASY; B1, B2 là MEDIUM; C1, C2 là HARD. Không rõ thì EASY. */
    @NonNull
    public static HomeTopic.Level levelOf(@Nullable String cefr) {
        if (cefr == null || cefr.isEmpty()) {
            return HomeTopic.Level.EASY;
        }
        switch (cefr.trim().toUpperCase(Locale.ROOT).charAt(0)) {
            case 'B':
                return HomeTopic.Level.MEDIUM;
            case 'C':
                return HomeTopic.Level.HARD;
            default:
                return HomeTopic.Level.EASY;
        }
    }

    /** "5-10" thành "5-10 minutes" (giống thiết kế); thiếu thì "5-10 minutes" mặc định để thẻ không trống. */
    @NonNull
    public static String minutesLabel(@Nullable String estimatedMinutes) {
        String value = estimatedMinutes == null ? "" : estimatedMinutes.trim();
        return (value.isEmpty() ? "5-10" : value) + " minutes";
    }

    /**
     * Ảnh minh họa: có 5 ảnh. Chủ đề quen thuộc dùng ảnh riêng; các chủ đề còn lại chọn theo mục tiêu đầu tiên
     * (DAILY là đồ ăn, TRAVEL là chỉ đường, WORK là phỏng vấn, EXAM là môi trường, FUN là mua sắm).
     */
    @DrawableRes
    public static int imageFor(@NonNull AiScenario scenario) {
        String id = scenario.id == null ? "" : scenario.id;
        switch (id) {
            case "ordering_food":
                return R.drawable.img_home_topic_food;
            case "giving_directions":
                return R.drawable.img_home_topic_directions;
            case "job_interview":
                return R.drawable.img_home_topic_interview;
            case "shopping_for_clothes":
                return R.drawable.img_home_topic_shopping;
            case "discussing_current_affairs":
                return R.drawable.img_home_topic_environment;
            default:
                break;
        }
        String goal = scenario.goals == null || scenario.goals.isEmpty() ? "" : scenario.goals.get(0);
        switch (goal) {
            case "TRAVEL":
                return R.drawable.img_home_topic_directions;
            case "WORK":
                return R.drawable.img_home_topic_interview;
            case "EXAM":
                return R.drawable.img_home_topic_environment;
            case "FUN":
                return R.drawable.img_home_topic_shopping;
            case "DAILY":
            default:
                return R.drawable.img_home_topic_food;
        }
    }

    @NonNull
    public static HomeTopic toHomeTopic(@NonNull AiScenario scenario) {
        return new HomeTopic(scenario.id == null ? "" : scenario.id, scenario.title == null ? "" : scenario.title,
                minutesLabel(scenario.estimatedMinutes), levelOf(scenario.level), imageFor(scenario));
    }

    @NonNull
    public static List<HomeTopic> toHomeTopics(@Nullable List<AiScenario> scenarios) {
        List<HomeTopic> topics = new ArrayList<>();
        if (scenarios != null) {
            for (AiScenario scenario : scenarios) {
                if (scenario != null && scenario.id != null) {
                    topics.add(toHomeTopic(scenario));
                }
            }
        }
        return topics;
    }
}

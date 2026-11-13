package com.example.pairup.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.home.HomeSampleData;
import com.example.pairup.home.HomeTopic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Danh sách chủ đề luyện nói với AI.
 *
 * <p>Thông tin cơ bản (tên, độ khó, thời lượng, ảnh) dùng chung với tab Trang chủ qua
 * {@link HomeSampleData}; phần kịch bản hội thoại là dữ liệu mẫu cố định.</p>
 */
public final class PracticeTopics {

    private static final Map<String, PracticeTopic> BY_ID = new LinkedHashMap<>();

    static {
        List<HomeTopic> homeTopics = HomeSampleData.topics();
        for (HomeTopic topic : homeTopics) {
            PracticeTopic practiceTopic = build(topic);
            BY_ID.put(practiceTopic.getId(), practiceTopic);
        }
    }

    private PracticeTopics() {
    }

    @NonNull
    public static List<PracticeTopic> all() {
        return new ArrayList<>(BY_ID.values());
    }

    @Nullable
    public static PracticeTopic find(@Nullable String id) {
        if (id == null) {
            return null;
        }
        return BY_ID.get(id);
    }

    /** Lấy chủ đề theo id, không có thì trả về chủ đề đầu tiên (tránh màn trắng khi dữ liệu lệch). */
    @NonNull
    public static PracticeTopic getOrDefault(@Nullable String id) {
        PracticeTopic topic = find(id);
        if (topic != null) {
            return topic;
        }
        List<PracticeTopic> all = all();
        return all.isEmpty() ? fallbackTopic() : all.get(0);
    }

    @NonNull
    private static PracticeTopic build(@NonNull HomeTopic topic) {
        String name = topic.getName();
        String id = slug(name);
        String level = PracticeTopic.levelLabelOf(topic);
        String tip = "luyện thêm \"I'd like to...\" để nói lịch sự hơn";
        List<String> questions;
        List<String> vocabulary;
        String scenario;
        String opening;

        if (name.equalsIgnoreCase("Ordering food")) {
            opening = "Good evening! Do you have a reservation?";
            questions = Arrays.asList(
                    "How many people are in your party?",
                    "Would you like to see the menu?",
                    "What would you like to order?",
                    "Would you like something to drink?",
                    "Is everything all right with your meal?",
                    "Would you like dessert or the bill?");
            vocabulary = Arrays.asList("appetizer", "main course", "medium rare", "bill", "reservation");
            scenario = "Bạn đang ở nhà hàng. Hãy thực hành gọi món, hỏi về thực đơn và yêu cầu "
                    + "thanh toán bằng tiếng Anh";
            tip = "luyện thêm \"I'd like to...\" để gọi món lịch sự hơn";
        } else if (name.equalsIgnoreCase("Giving Directions")) {
            opening = "Excuse me, could you tell me how to get to the museum?";
            questions = Arrays.asList(
                    "Is it far from here?",
                    "Should I take a bus or walk?",
                    "Where is the nearest bus stop?",
                    "Thank you! Is there a café near the museum?");
            vocabulary = Arrays.asList("go straight", "turn left", "traffic lights", "corner", "opposite");
            scenario = "Một du khách hỏi đường đến bảo tàng. Hãy chỉ đường rõ ràng bằng tiếng Anh.";
            tip = "dùng \"go straight\", \"turn left\" và \"on your right\" để chỉ đường tự nhiên hơn";
        } else if (name.equalsIgnoreCase("Interview")) {
            opening = "Good morning! Please tell me a little about yourself.";
            questions = Arrays.asList(
                    "Why do you want to work here?",
                    "What are your strengths?",
                    "Tell me about a challenge you faced.",
                    "Do you have any questions for us?");
            vocabulary = Arrays.asList("experience", "strength", "teamwork", "challenge", "opportunity");
            scenario = "Bạn đang trong một buổi phỏng vấn xin việc. Hãy trả lời tự tin bằng tiếng Anh.";
            tip = "nêu ví dụ cụ thể khi nói về kinh nghiệm và điểm mạnh của bạn";
        } else if (name.equalsIgnoreCase("Shopping")) {
            opening = "Hi! Can I help you find anything?";
            questions = Arrays.asList(
                    "What size are you looking for?",
                    "Would you like to try it on?",
                    "How would you like to pay?",
                    "Do you need a bag?");
            vocabulary = Arrays.asList("size", "fitting room", "discount", "receipt", "cash");
            scenario = "Bạn đang mua sắm trong trung tâm thương mại. Hãy hỏi giá, chọn size và "
                    + "thanh toán bằng tiếng Anh.";
            tip = "hỏi \"How much is it?\" và \"Can I try it on?\" khi mua sắm";
        } else {
            opening = "What do you think is the biggest environmental problem today?";
            questions = Arrays.asList(
                    "What can individuals do to help?",
                    "Do you recycle at home?",
                    "Should governments do more?",
                    "How can we encourage others to protect the environment?");
            vocabulary = Arrays.asList("pollution", "recycle", "climate change", "sustainable", "waste");
            scenario = "Bạn đang thảo luận về môi trường với gia sư AI. Hãy nêu ý kiến và giải thích "
                    + "bằng tiếng Anh.";
            tip = "dùng \"I think...\" và \"because...\" để nêu ý kiến và lý do rõ ràng hơn";
        }

        return new PracticeTopic(id, name, level, topic.getMinutesLabel(), topic.getImageRes(),
                scenario, opening, questions, vocabulary, tip);
    }

    @NonNull
    private static PracticeTopic fallbackTopic() {
        return new PracticeTopic("ordering_food", "Ordering food", "EASY", "5-10 minutes",
                com.example.pairup.R.drawable.img_home_topic_food,
                "Bạn đang ở nhà hàng. Hãy thực hành gọi món bằng tiếng Anh.",
                "Good evening! Do you have a reservation?",
                Arrays.asList("What would you like to order?", "Would you like something to drink?"),
                Arrays.asList("menu", "bill"),
                "luyện thêm \"I'd like to...\" để nói lịch sự hơn");
    }

    @NonNull
    public static String slug(@NonNull String name) {
        return name.toLowerCase(Locale.ROOT)
                .replace(' ', '_')
                .replaceAll("[^a-z0-9_]", "");
    }
}

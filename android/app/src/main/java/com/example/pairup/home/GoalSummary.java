package com.example.pairup.home;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.example.pairup.network.ApiModels.GoalToday;
import com.example.pairup.network.ApiModels.PracticeSession;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Mục tiêu hôm nay đã được xử lý sẵn cho giao diện, dựng từ {@code GET /api/goals/today} (xem {@link GoalViewModel}). Thuần Java, không phụ thuộc Android
 * nên test được trên JVM.
 *
 * <p>Quy ước: server trả thời gian bằng GIÂY; giao diện hiện số phút LÀM TRÒN XUỐNG (7 phút 50 giây hiện 7 phút), riêng buổi dưới một phút hiện số giây.
 * Giờ bắt đầu (UTC) được đổi sang múi giờ của máy. Trạng thái ({@link #state}) lấy nguyên từ server, không tự suy lại từ số phút.</p>
 */
public final class GoalSummary {

    public static final String NOT_STARTED = "NOT_STARTED";
    public static final String IN_PROGRESS = "IN_PROGRESS";
    public static final String ACHIEVED = "ACHIEVED";

    private static final DateTimeFormatter HOUR_MINUTE = DateTimeFormatter.ofPattern("HH:mm");

    /** Tổng thời gian luyện với gia sư AI theo một chủ đề (gộp mọi buổi cùng chủ đề trong ngày). */
    public static final class TopicRow {
        public final String topic;
        public final int seconds;

        TopicRow(String topic, int seconds) {
            this.topic = topic;
            this.seconds = seconds;
        }
    }

    /** Một buổi luyện với người: tên, giờ bắt đầu theo giờ máy, thời lượng. */
    public static final class PersonRow {
        public final String name;
        public final String time;
        public final int seconds;

        PersonRow(String name, String time, int seconds) {
            this.name = name;
            this.time = time;
            this.seconds = seconds;
        }
    }

    /** NOT_STARTED, IN_PROGRESS hoặc ACHIEVED. */
    @NonNull
    public final String state;
    /** Mục tiêu CỦA HÔM NAY (phút). Đổi mục tiêu chỉ áp dụng từ ngày mai nên số này không đổi trong ngày. */
    public final int goalMinutes;
    /** Mục tiêu người dùng đang đặt trong hồ sơ (phút): có hiệu lực từ ngày mai. Bằng {@link #goalMinutes} nếu chưa đổi. */
    public final int nextGoalMinutes;
    public final long doneSeconds;
    public final int doneMinutes;
    public final int streakCurrent;
    public final int streakBest;
    /** Chuỗi đang có nhưng hôm nay chưa đạt: sẽ mất nếu không luyện đủ trước 24:00. */
    public final boolean streakAtRisk;
    public final int aiSeconds;
    public final int peopleSeconds;
    /** Theo chủ đề, chủ đề luyện gần nhất trước. */
    @NonNull
    public final List<TopicRow> aiTopics;
    /** Mới nhất trước. */
    @NonNull
    public final List<PersonRow> people;
    /** Chủ đề và giờ của buổi AI gần nhất hôm nay; null nếu chưa có. */
    @Nullable
    public final String lastAiTopic;
    @Nullable
    public final String lastAiTime;
    /** Số bạn bè đang online với mình lúc tải (thẻ "N bạn luyện đang online"); 0 thì không hiện thẻ. */
    public final int onlineFriends;

    private GoalSummary(String state, int goalMinutes, int nextGoalMinutes, long doneSeconds, int streakCurrent, int streakBest,
                        boolean streakAtRisk, int aiSeconds, int peopleSeconds, List<TopicRow> aiTopics, List<PersonRow> people,
                        String lastAiTopic, String lastAiTime, int onlineFriends) {
        this.state = state;
        this.goalMinutes = goalMinutes;
        this.nextGoalMinutes = nextGoalMinutes;
        this.doneSeconds = doneSeconds;
        this.doneMinutes = (int) (doneSeconds / 60);
        this.streakCurrent = streakCurrent;
        this.streakBest = streakBest;
        this.streakAtRisk = streakAtRisk;
        this.aiSeconds = aiSeconds;
        this.peopleSeconds = peopleSeconds;
        this.aiTopics = aiTopics;
        this.people = people;
        this.lastAiTopic = lastAiTopic;
        this.lastAiTime = lastAiTime;
        this.onlineFriends = onlineFriends;
    }

    /**
     * @param today           kết quả {@code GET /api/goals/today}
     * @param nextGoalMinutes mục tiêu đang đặt trong hồ sơ (có hiệu lực từ ngày mai); 0 hoặc âm thì dùng mục tiêu hôm nay
     * @param zone            múi giờ để đổi giờ bắt đầu buổi luyện (thường là múi giờ của máy)
     */
    @NonNull
    public static GoalSummary from(@NonNull GoalToday today, int nextGoalMinutes, @NonNull ZoneId zone) {
        int aiSeconds = 0;
        int peopleSeconds = 0;
        Map<String, Integer> byTopic = new LinkedHashMap<>();
        List<PersonRow> people = new ArrayList<>();
        String lastAiTopic = null;
        String lastAiTime = null;
        if (today.sessions != null) {
            for (PracticeSession s : today.sessions) {      // server trả mới nhất trước
                if ("AI".equals(s.kind)) {
                    aiSeconds += s.durationSeconds;
                    String topic = s.topic == null || s.topic.isBlank() ? "?" : s.topic;
                    byTopic.merge(topic, s.durationSeconds, Integer::sum);
                    if (lastAiTopic == null) {
                        lastAiTopic = topic;
                        lastAiTime = time(s.startedAt, zone);
                    }
                } else {
                    peopleSeconds += s.durationSeconds;
                    String name = s.peer == null || s.peer.displayName == null ? "Người dùng" : s.peer.displayName;
                    people.add(new PersonRow(name, time(s.startedAt, zone), s.durationSeconds));
                }
            }
        }
        List<TopicRow> topics = new ArrayList<>();
        for (Map.Entry<String, Integer> e : byTopic.entrySet()) {
            topics.add(new TopicRow(e.getKey(), e.getValue()));
        }
        int streakCurrent = today.streak == null ? 0 : today.streak.current;
        int streakBest = today.streak == null ? 0 : today.streak.best;
        boolean atRisk = today.streak != null && today.streak.atRisk;
        return new GoalSummary(today.state == null ? NOT_STARTED : today.state, today.goalMinutes,
                nextGoalMinutes > 0 ? nextGoalMinutes : today.goalMinutes, today.doneSeconds, streakCurrent, streakBest, atRisk,
                aiSeconds, peopleSeconds, topics, people, lastAiTopic, lastAiTime, (int) Math.max(0, Math.min(today.onlineFriends, Integer.MAX_VALUE)));
    }

    /** Số phút làm tròn xuống của một khoảng thời gian tính bằng giây. */
    public static int minutesOf(long seconds) {
        return (int) (seconds / 60);
    }

    /** Giờ "HH:mm" theo múi giờ {@code zone}; chuỗi rỗng nếu không đọc được. */
    @NonNull
    static String time(@Nullable String iso, @NonNull ZoneId zone) {
        if (iso == null) {
            return "";
        }
        try {
            return Instant.parse(iso).atZone(zone).format(HOUR_MINUTE);
        } catch (DateTimeParseException e) {
            return "";
        }
    }
}

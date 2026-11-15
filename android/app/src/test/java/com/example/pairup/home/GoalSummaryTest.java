package com.example.pairup.home;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.pairup.network.ApiModels.GoalToday;
import com.example.pairup.network.ApiModels.PracticePeer;
import com.example.pairup.network.ApiModels.PracticeSession;
import com.example.pairup.network.ApiModels.Streak;
import java.time.ZoneId;
import java.util.ArrayList;
import org.junit.Test;

/** Gộp dữ liệu {@code GET /api/goals/today} cho giao diện: phút làm tròn xuống, theo chủ đề, theo người, giờ theo múi giờ của máy. */
public class GoalSummaryTest {

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    private static GoalToday today(String state, int goal, long done) {
        GoalToday t = new GoalToday();
        t.state = state;
        t.goalMinutes = goal;
        t.doneSeconds = done;
        t.streak = new Streak();
        t.sessions = new ArrayList<>();
        return t;
    }

    private static PracticeSession ai(long id, String topic, int seconds, String startedAt) {
        PracticeSession s = new PracticeSession();
        s.id = id;
        s.kind = "AI";
        s.topic = topic;
        s.durationSeconds = seconds;
        s.startedAt = startedAt;
        return s;
    }

    private static PracticeSession human(long id, String name, int seconds, String startedAt) {
        PracticeSession s = new PracticeSession();
        s.id = id;
        s.kind = "HUMAN";
        s.durationSeconds = seconds;
        s.startedAt = startedAt;
        if (name != null) {
            s.peer = new PracticePeer();
            s.peer.displayName = name;
        }
        return s;
    }

    @Test
    public void minutesAreRoundedDown() {
        GoalSummary s = GoalSummary.from(today(GoalSummary.IN_PROGRESS, 10, 479), 0, VN);
        assertEquals(7, s.doneMinutes);
        assertEquals(479, s.doneSeconds);
        assertEquals(GoalSummary.IN_PROGRESS, s.state);
    }

    @Test
    public void nextGoalDefaultsToTodaysGoalWhenProfileMissing() {
        assertEquals(10, GoalSummary.from(today(GoalSummary.NOT_STARTED, 10, 0), 0, VN).nextGoalMinutes);
        assertEquals(15, GoalSummary.from(today(GoalSummary.NOT_STARTED, 10, 0), 15, VN).nextGoalMinutes);
        assertEquals("hôm nay vẫn giữ mục tiêu cũ", 10, GoalSummary.from(today(GoalSummary.NOT_STARTED, 10, 0), 15, VN).goalMinutes);
    }

    @Test
    public void streakFieldsAreCopied() {
        GoalToday t = today(GoalSummary.IN_PROGRESS, 10, 100);
        t.streak.current = 12;
        t.streak.best = 15;
        t.streak.atRisk = true;
        GoalSummary s = GoalSummary.from(t, 0, VN);
        assertEquals(12, s.streakCurrent);
        assertEquals(15, s.streakBest);
        assertTrue(s.streakAtRisk);
    }

    @Test
    public void missingStreakMeansNoStreak() {
        GoalToday t = today(GoalSummary.NOT_STARTED, 10, 0);
        t.streak = null;
        GoalSummary s = GoalSummary.from(t, 0, VN);
        assertEquals(0, s.streakCurrent);
        assertFalse(s.streakAtRisk);
    }

    @Test
    public void aiSessionsAreGroupedByTopicNewestFirst() {
        GoalToday t = today(GoalSummary.IN_PROGRESS, 10, 600);
        t.sessions.add(ai(3, "Gọi món", 120, "2026-11-01T13:45:00Z"));
        t.sessions.add(ai(2, "Phỏng vấn", 240, "2026-11-01T12:00:00Z"));
        t.sessions.add(ai(1, "Gọi món", 60, "2026-11-01T11:00:00Z"));

        GoalSummary s = GoalSummary.from(t, 0, VN);

        assertEquals(420, s.aiSeconds);
        assertEquals(2, s.aiTopics.size());
        assertEquals("Gọi món", s.aiTopics.get(0).topic);
        assertEquals(180, s.aiTopics.get(0).seconds);
        assertEquals("Phỏng vấn", s.aiTopics.get(1).topic);
        assertEquals("Gọi món", s.lastAiTopic);
        assertEquals("giờ UTC 13:45 là 20:45 giờ Việt Nam", "20:45", s.lastAiTime);
    }

    @Test
    public void peopleSessionsKeepServerOrderAndNames() {
        GoalToday t = today(GoalSummary.IN_PROGRESS, 10, 180);
        t.sessions.add(human(2, "Linh", 120, "2026-11-01T11:40:00Z"));
        t.sessions.add(human(1, null, 60, "2026-11-01T11:05:00Z"));

        GoalSummary s = GoalSummary.from(t, 0, VN);

        assertEquals(180, s.peopleSeconds);
        assertEquals(2, s.people.size());
        assertEquals("Linh", s.people.get(0).name);
        assertEquals("18:40", s.people.get(0).time);
        assertEquals("người đã xóa tài khoản vẫn có tên hiển thị", "Người dùng", s.people.get(1).name);
        assertNull(s.lastAiTopic);
    }

    @Test
    public void noSessionsIsEmpty() {
        GoalToday t = today(GoalSummary.NOT_STARTED, 10, 0);
        t.sessions = null;
        GoalSummary s = GoalSummary.from(t, 0, VN);
        assertTrue(s.aiTopics.isEmpty());
        assertTrue(s.people.isEmpty());
        assertEquals(0, s.aiSeconds + s.peopleSeconds);
    }

    @Test
    public void onlineFriendsPassesThroughAndNeverGoesNegative() {
        GoalToday t = today(GoalSummary.NOT_STARTED, 10, 0);
        assertEquals("server cũ chưa có trường này thì là 0", 0, GoalSummary.from(t, 0, VN).onlineFriends);
        t.onlineFriends = 3;
        assertEquals(3, GoalSummary.from(t, 0, VN).onlineFriends);
        t.onlineFriends = -5;
        assertEquals(0, GoalSummary.from(t, 0, VN).onlineFriends);
    }

    @Test
    public void timeHandlesBadInput() {
        assertEquals("", GoalSummary.time(null, VN));
        assertEquals("", GoalSummary.time("khong-phai-gio", VN));
    }
}

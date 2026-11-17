package com.pairup.progress;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.progress.service.GoalCalendar;
import com.pairup.support.Api;
import com.pairup.support.IntegrationTest;
import com.pairup.support.Json;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Màn Tiến bộ: GET /api/progress (chuỗi ngày, mục tiêu hôm nay, tổng theo tuần/tháng, biểu đồ, tiến độ lên trình độ). */
class ProgressTest extends IntegrationTest {

    @Autowired GoalCalendar calendar;

    // ------------------------------------------------------------------ hàm hỗ trợ

    private Api.Resp progress(Account a) {
        return api.get("/api/progress", a.accessToken());
    }

    private Api.Resp progress(Account a, String query) {
        return api.get("/api/progress" + query, a.accessToken());
    }

    /** Khai báo một buổi luyện AI qua API thử, {@code daysAgo} ngày trước. Nên gọi từ ngày CŨ đến ngày MỚI. */
    private void ai(Account a, int seconds, int daysAgo) {
        var r = api.post("/api/dev/practice", Json.of("kind", "AI", "topic", "Chu de", "seconds", seconds, "daysAgo", daysAgo), a.accessToken());
        assertThat(r.status()).as("khai báo buổi luyện: %s", r.body()).isEqualTo(200);
    }

    private void human(Account a, Account peer, int seconds, int daysAgo) {
        var r = api.post("/api/dev/practice", Json.of("kind", "HUMAN", "peerId", userId(peer.email()), "seconds", seconds, "daysAgo", daysAgo),
                a.accessToken());
        assertThat(r.status()).as("khai báo buổi luyện: %s", r.body()).isEqualTo(200);
    }

    private void setLevel(Account a, String level, int changedDaysAgo) {
        jdbc.update("update users set level = ?, level_changed_at = now() - (? * interval '1 day') where email = ?", level, changedDaysAgo, a.email());
    }

    private static boolean isNullOrMissing(Api.Resp r, String path) {
        return !r.has(path) || r.at(path) == null;
    }

    // ------------------------------------------------------------------ tài khoản mới

    @Test
    @DisplayName("Tài khoản mới chưa luyện: mọi số liệu bằng 0, biểu đồ 7 ngày kết thúc ở hôm nay, tiến độ B1 sang B2 là 0%")
    void emptyAccount() {
        var a = newVerifiedAccount();

        var r = progress(a);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<Integer>at("$.streak.current")).isZero();
        assertThat(r.<String>at("$.today.state")).isEqualTo("NOT_STARTED");
        assertThat(r.<Integer>at("$.today.goalMinutes")).isEqualTo(10);
        assertThat(r.<Number>at("$.today.doneSeconds").longValue()).isZero();
        assertThat(r.<Number>at("$.totals.weekSeconds").longValue()).isZero();
        assertThat(r.<Number>at("$.totals.monthSeconds").longValue()).isZero();
        assertThat(r.<Number>at("$.totals.allSeconds").longValue()).isZero();

        List<String> dates = r.at("$.chart[*].date");
        assertThat(dates).hasSize(7);
        assertThat(dates.get(6)).isEqualTo(calendar.today().toString());
        assertThat(dates.get(0)).isEqualTo(calendar.today().minusDays(6).toString());
        assertThat(r.<List<Integer>>at("$.chart[*].secondsAi")).containsOnly(0);

        assertThat(r.<String>at("$.level.currentLevel")).isEqualTo("B1");
        assertThat(r.<String>at("$.level.nextLevel")).isEqualTo("B2");
        assertThat(r.<Integer>at("$.level.minutes.required")).isEqualTo(450);
        assertThat(r.<Integer>at("$.level.minutes.current")).isZero();
        assertThat(r.<Boolean>at("$.level.minutes.available")).isTrue();
        assertThat(r.<Integer>at("$.level.streak.required")).isEqualTo(7);
        assertThat(r.<Boolean>at("$.level.score.available")).isTrue();
        assertThat(r.<Integer>at("$.level.score.required")).isEqualTo(80);
        assertThat(r.<Integer>at("$.level.percent")).isZero();
    }

    // ------------------------------------------------------------------ tổng và biểu đồ

    @Test
    @DisplayName("Tổng theo tuần, tháng, tất cả (tách AI và người) và các cột biểu đồ khớp với các buổi đã luyện")
    void totalsAndChart() {
        var a = newVerifiedAccount();
        var peer = newVerifiedAccount();
        human(a, peer, 200, 40);        // 40 ngày trước
        human(a, peer, 300, 1);         // hôm qua
        ai(a, 600, 0);                  // hôm nay, đủ mục tiêu 10 phút

        var r = progress(a);

        LocalDate today = calendar.today();
        long week = 600 + (!today.minusDays(1).isBefore(today.with(DayOfWeek.MONDAY)) ? 300 : 0);
        long month = 600 + (!today.minusDays(1).isBefore(today.withDayOfMonth(1)) ? 300 : 0)
                + (!today.minusDays(40).isBefore(today.withDayOfMonth(1)) ? 200 : 0);
        assertThat(r.<Number>at("$.totals.weekSeconds").longValue()).isEqualTo(week);
        assertThat(r.<Number>at("$.totals.monthSeconds").longValue()).isEqualTo(month);
        assertThat(r.<Number>at("$.totals.allSeconds").longValue()).isEqualTo(1100);
        assertThat(r.<Number>at("$.totals.allAiSeconds").longValue()).isEqualTo(600);
        assertThat(r.<Number>at("$.totals.allHumanSeconds").longValue()).isEqualTo(500);

        assertThat(r.<Integer>at("$.chart[6].secondsAi")).isEqualTo(600);
        assertThat(r.<Boolean>at("$.chart[6].goalReached")).isTrue();
        assertThat(r.<Integer>at("$.chart[5].secondsHuman")).isEqualTo(300);
        assertThat(r.<Boolean>at("$.chart[5].goalReached")).as("300 giây chưa đủ mục tiêu 10 phút").isFalse();
        assertThat(r.<Integer>at("$.chart[0].secondsAi")).isZero();

        assertThat(r.<String>at("$.today.state")).isEqualTo("ACHIEVED");
        assertThat(r.<Number>at("$.today.doneSeconds").longValue()).isEqualTo(600);
    }

    @Test
    @DisplayName("Chuỗi ngày giống GET /api/goals/today")
    void streakMatchesGoals() {
        var a = newVerifiedAccount();
        ai(a, 600, 2);
        ai(a, 600, 1);
        ai(a, 600, 0);

        var goals = api.get("/api/goals/today", a.accessToken());
        var r = progress(a);

        assertThat(r.<Integer>at("$.streak.current")).isEqualTo(3);
        assertThat(r.<Integer>at("$.streak.current")).isEqualTo(goals.<Integer>at("$.streak.current"));
        assertThat(r.<Integer>at("$.streak.best")).isEqualTo(goals.<Integer>at("$.streak.best"));
        assertThat(r.<Boolean>at("$.streak.atRisk")).isEqualTo(goals.<Boolean>at("$.streak.atRisk"));
    }

    @Test
    @DisplayName("days chọn số cột của biểu đồ (1 đến 90, mặc định 7); ngoài khoảng hoặc không phải số thì 400")
    void chartDays() {
        var a = newVerifiedAccount();

        assertThat(progress(a, "?days=30").<List<Object>>at("$.chart")).hasSize(30);
        assertThat(progress(a, "?days=1").<List<Object>>at("$.chart")).hasSize(1);
        assertThat(progress(a, "?days=90").<List<Object>>at("$.chart")).hasSize(90);
        for (String bad : new String[] {"0", "91", "-3", "abc"}) {
            var r = progress(a, "?days=" + bad);
            assertThat(r.status()).as("days=%s", bad).isEqualTo(400);
        }
        assertThat(progress(a, "?days=0").code()).isEqualTo("VALIDATION_ERROR");
    }

    // ------------------------------------------------------------------ tiến độ lên trình độ

    @Test
    @DisplayName("Tiến độ lên trình độ: số phút (mỗi ngày tối đa 60 phút) và chuỗi ngày chỉ tính từ lần đổi trình độ; chưa có buổi AI nào nên điểm là 0%")
    void levelProgress() {
        var a = newVerifiedAccount();
        setLevel(a, "A1", 20);                      // lên A2 cần 150 phút; trình độ đổi cách đây 20 ngày
        ai(a, 3000, 25);                            // TRƯỚC mốc đổi trình độ: không được tính
        for (int daysAgo = 7; daysAgo >= 1; daysAgo--) {
            ai(a, 600, daysAgo);                    // 7 ngày liên tiếp, mỗi ngày 10 phút
        }
        ai(a, 7200, 0);                             // hôm nay nói 120 phút nhưng chỉ tính tối đa 60 phút

        var r = progress(a);

        assertThat(r.<String>at("$.level.currentLevel")).isEqualTo("A1");
        assertThat(r.<String>at("$.level.nextLevel")).isEqualTo("A2");
        assertThat(r.<Integer>at("$.level.minutes.required")).isEqualTo(150);
        assertThat(r.<Integer>at("$.level.minutes.current")).as("7 x 10 phút + 60 phút (đã giới hạn)").isEqualTo(130);
        assertThat(r.<Integer>at("$.level.minutes.percent")).isEqualTo(86);
        assertThat(r.<Integer>at("$.level.streak.current")).as("8 ngày liên tiếp kể từ mốc, ngày trước mốc không tính").isEqualTo(8);
        assertThat(r.<Integer>at("$.level.streak.percent")).isEqualTo(100);
        assertThat(r.<Boolean>at("$.level.score.available")).isTrue();
        assertThat(r.<Integer>at("$.level.score.percent")).as("chưa có buổi AI nào có điểm").isZero();
        assertThat(r.<Integer>at("$.level.scoreSessions.current")).isZero();
        assertThat(r.<Integer>at("$.level.scoreSessions.required")).isEqualTo(10);
        assertThat(r.<Integer>at("$.level.percent")).as("trung bình (86 + 100 + 0) / 3").isEqualTo(62);
    }

    @Test
    @DisplayName("Chuỗi ngày bị đứt giữa chừng: lấy đoạn liên tiếp DÀI NHẤT kể từ lần đổi trình độ")
    void longestStreakInPeriod() {
        var a = newVerifiedAccount();
        setLevel(a, "B1", 30);
        ai(a, 600, 10);                             // đoạn 1: 2 ngày (10, 9)
        ai(a, 600, 9);
        ai(a, 600, 6);                              // đoạn 2: 3 ngày (6, 5, 4)
        ai(a, 600, 5);
        ai(a, 600, 4);

        var r = progress(a);

        assertThat(r.<Integer>at("$.level.streak.current")).isEqualTo(3);
        assertThat(r.<Integer>at("$.level.streak.percent")).isEqualTo(42);          // 3 x 100 / 7
    }

    @Test
    @DisplayName("Ngày chưa đạt mục tiêu không nối chuỗi")
    void daysBelowGoalDoNotCount() {
        var a = newVerifiedAccount();
        ai(a, 600, 2);
        ai(a, 300, 1);                              // chưa đủ 10 phút
        ai(a, 600, 0);

        var r = progress(a);

        assertThat(r.<Integer>at("$.level.streak.current")).isEqualTo(1);
    }

    @Test
    @DisplayName("Đã ở trình độ cao nhất (C2): không còn mức kế tiếp, tiến độ 100 và ba điều kiện là null")
    void highestLevel() {
        var a = newVerifiedAccount();
        setLevel(a, "C2", 5);

        var r = progress(a);

        assertThat(r.<String>at("$.level.currentLevel")).isEqualTo("C2");
        assertThat(isNullOrMissing(r, "$.level.nextLevel")).isTrue();
        assertThat(r.<Integer>at("$.level.percent")).isEqualTo(100);
        assertThat(isNullOrMissing(r, "$.level.minutes")).isTrue();
        assertThat(isNullOrMissing(r, "$.level.streak")).isTrue();
        assertThat(isNullOrMissing(r, "$.level.score")).isTrue();
    }

    @Test
    @DisplayName("Ngưỡng số phút tăng dần theo mức: lên A2 cần 150, B1 cần 300, B2 cần 450, C1 cần 600, C2 cần 800")
    void thresholdsPerLevel() {
        var a = newVerifiedAccount();
        String[][] cases = {{"A1", "A2", "150"}, {"A2", "B1", "300"}, {"B1", "B2", "450"}, {"B2", "C1", "600"}, {"C1", "C2", "800"}};
        for (String[] c : cases) {
            setLevel(a, c[0], 1);

            var r = progress(a);

            assertThat(r.<String>at("$.level.nextLevel")).as("mức kế tiếp của %s", c[0]).isEqualTo(c[1]);
            assertThat(r.<Integer>at("$.level.minutes.required")).as("ngưỡng lên %s", c[1]).isEqualTo(Integer.parseInt(c[2]));
        }
    }

    // ------------------------------------------------------------------ quyền truy cập

    @Test
    @DisplayName("Mỗi người chỉ thấy tiến bộ của mình; chưa đăng nhập thì 401")
    void authenticationAndIsolation() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        ai(a, 600, 0);

        assertThat(progress(a).<Number>at("$.totals.allSeconds").longValue()).isEqualTo(600);
        assertThat(progress(b).<Number>at("$.totals.allSeconds").longValue()).isZero();
        assertThat(api.get("/api/progress").status()).isEqualTo(401);
    }
}

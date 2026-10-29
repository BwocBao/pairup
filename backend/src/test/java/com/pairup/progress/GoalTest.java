package com.pairup.progress;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.progress.service.DevPracticeService;
import com.pairup.progress.service.PracticeService;
import com.pairup.progress.service.PracticeService.Kind;
import com.pairup.progress.service.PracticeService.Practice;
import com.pairup.support.Api;
import com.pairup.support.IntegrationTest;
import com.pairup.support.Json;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;

/** "Mục tiêu hôm nay": GET /api/goals/today, ghi nhận buổi luyện (qua API thử và PracticeService), chuỗi ngày, đổi mục tiêu. */
class GoalTest extends IntegrationTest {

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    @Autowired PracticeService practice;
    @Autowired DevPracticeService devPractice;

    // ------------------------------------------------------------------ hàm hỗ trợ

    private Api.Resp today(Account a) {
        return api.get("/api/goals/today", a.accessToken());
    }

    /** Khai báo một buổi luyện qua API thử. */
    private Api.Resp dev(Account a, String body) {
        return api.post("/api/dev/practice", body, a.accessToken());
    }

    private Api.Resp ai(Account a, String topic, int seconds, int daysAgo) {
        return dev(a, Json.of("kind", "AI", "topic", topic, "seconds", seconds, "daysAgo", daysAgo));
    }

    private Api.Resp human(Account a, Account peer, int seconds, int daysAgo) {
        return dev(a, Json.of("kind", "HUMAN", "peerId", userId(peer.email()), "seconds", seconds, "daysAgo", daysAgo));
    }

    /** Luyện vừa đủ mục tiêu mặc định (10 phút) của một ngày. */
    private void reachGoal(Account a, int daysAgo) {
        assertThat(ai(a, "Chu de", 600, daysAgo).status()).isEqualTo(200);
    }

    private LocalDate vnToday() {
        return LocalDate.now(VN);
    }

    private int rows(String table, Account a) {
        return jdbc.queryForObject("select count(*) from " + table + " where user_id = ?", Integer.class, userId(a.email()));
    }

    /** Dời toàn bộ dữ liệu luyện tập lùi một ngày, như thể nửa đêm vừa qua. */
    private void passMidnight() {
        jdbc.update("update daily_activity set activity_date = activity_date - 1");
        jdbc.update("update practice_log set activity_date = activity_date - 1");
        jdbc.update("update users set last_goal_date = last_goal_date - 1");
    }

    // ------------------------------------------------------------------ ba trạng thái

    @Test
    @DisplayName("Chưa luyện: NOT_STARTED, mục tiêu 10 phút, 0 giây, chuỗi 0, không có buổi nào; chỉ ĐỌC nên không tạo dòng trong CSDL")
    void notStarted() {
        var a = newVerifiedAccount();

        var r = today(a);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.date")).isEqualTo(vnToday().toString());
        assertThat(r.<String>at("$.state")).isEqualTo("NOT_STARTED");
        assertThat(r.<Integer>at("$.goalMinutes")).isEqualTo(10);
        assertThat(r.<Number>at("$.doneSeconds").longValue()).isZero();
        assertThat(r.<Integer>at("$.streak.current")).isZero();
        assertThat(r.<Integer>at("$.streak.best")).isZero();
        assertThat(r.<Boolean>at("$.streak.atRisk")).isFalse();
        assertThat(r.<List<Object>>at("$.sessions")).isEmpty();
        assertThat(rows("daily_activity", a)).isZero();
    }

    @Test
    @DisplayName("Đang đạt: AI 240 giây + người 180 giây = 420; danh sách mới nhất trước; buổi AI có chủ đề không có người, buổi người có người không có chủ đề")
    void inProgressWithDetails() {
        var a = newVerifiedAccount();
        var linh = newVerifiedAccount();
        String linhName = jdbc.queryForObject("select display_name from users where email = ?", String.class, linh.email());

        var first = ai(a, "Gọi món ở nhà hàng", 240, 0);
        var second = human(a, linh, 180, 0);

        assertThat(first.status()).isEqualTo(200);
        assertThat(first.<Boolean>at("$.counted")).isTrue();
        assertThat(second.<Boolean>at("$.counted")).isTrue();
        var r = today(a);
        assertThat(r.<String>at("$.state")).isEqualTo("IN_PROGRESS");
        assertThat(r.<Number>at("$.doneSeconds").longValue()).isEqualTo(420);
        assertThat(r.<Integer>at("$.goalMinutes")).isEqualTo(10);
        assertThat(r.<Boolean>at("$.streak.atRisk")).isFalse();
        assertThat(r.<List<Object>>at("$.sessions")).hasSize(2);
        assertThat(r.<String>at("$.sessions[0].kind")).isEqualTo("HUMAN");
        assertThat(r.<Integer>at("$.sessions[0].durationSeconds")).isEqualTo(180);
        assertThat(r.<String>at("$.sessions[0].peer.displayName")).isEqualTo(linhName);
        assertThat(r.<Number>at("$.sessions[0].peer.id").longValue()).isEqualTo(userId(linh.email()));
        assertThat(r.<Object>at("$.sessions[0].topic")).isNull();
        assertThat(r.<String>at("$.sessions[1].kind")).isEqualTo("AI");
        assertThat(r.<String>at("$.sessions[1].topic")).isEqualTo("Gọi món ở nhà hàng");
        assertThat(r.<Integer>at("$.sessions[1].durationSeconds")).isEqualTo(240);
        assertThat(r.<Object>at("$.sessions[1].peer")).isNull();
        assertThat(r.<String>at("$.sessions[1].startedAt")).isNotBlank();
        // phản hồi của API thử cũng mang đúng trạng thái hôm nay
        assertThat(second.<String>at("$.today.state")).isEqualTo("IN_PROGRESS");
        assertThat(second.<Number>at("$.today.doneSeconds").longValue()).isEqualTo(420);
    }

    @Test
    @DisplayName("Đạt đúng 600 giây (570 chưa đạt, thêm 30 giây vừa đủ): ACHIEVED, chuỗi 1, kỷ lục 1; luyện thêm vẫn ACHIEVED và chuỗi không tăng lần hai")
    void achievedExactlyAtGoal() {
        var a = newVerifiedAccount();
        ai(a, "A", 300, 0);
        ai(a, "B", 270, 0);
        assertThat(today(a).<String>at("$.state")).isEqualTo("IN_PROGRESS");

        ai(a, "C", 30, 0);

        var r = today(a);
        assertThat(r.<String>at("$.state")).isEqualTo("ACHIEVED");
        assertThat(r.<Number>at("$.doneSeconds").longValue()).isEqualTo(600);
        assertThat(r.<Integer>at("$.streak.current")).isEqualTo(1);
        assertThat(r.<Integer>at("$.streak.best")).isEqualTo(1);
        assertThat(r.<Boolean>at("$.streak.atRisk")).isFalse();

        ai(a, "D", 100, 0);
        var more = today(a);
        assertThat(more.<String>at("$.state")).isEqualTo("ACHIEVED");
        assertThat(more.<Number>at("$.doneSeconds").longValue()).isEqualTo(700);
        assertThat(more.<Integer>at("$.streak.current")).isEqualTo(1);
    }

    @Test
    @DisplayName("Buổi dưới 30 giây không được tính (29 bị bỏ, 30 được tính): không cộng giây, không có dòng nhật ký")
    void tooShortSessionIgnored() {
        var a = newVerifiedAccount();

        var tooShort = ai(a, "Chu de", 29, 0);
        assertThat(tooShort.<Boolean>at("$.counted")).isFalse();
        assertThat(today(a).<String>at("$.state")).isEqualTo("NOT_STARTED");
        assertThat(rows("practice_log", a)).isZero();
        assertThat(rows("daily_activity", a)).isZero();

        var ok = ai(a, "Chu de", 30, 0);
        assertThat(ok.<Boolean>at("$.counted")).isTrue();
        assertThat(today(a).<Number>at("$.doneSeconds").longValue()).isEqualTo(30);
    }

    // ------------------------------------------------------------------ chuỗi ngày

    @Test
    @DisplayName("Đạt mục tiêu 3 ngày liên tiếp (cách đây 2, 1, 0 ngày): chuỗi 3, kỷ lục 3")
    void streakGrowsOnConsecutiveDays() {
        var a = newVerifiedAccount();
        reachGoal(a, 2);
        reachGoal(a, 1);
        reachGoal(a, 0);

        var r = today(a);

        assertThat(r.<Integer>at("$.streak.current")).isEqualTo(3);
        assertThat(r.<Integer>at("$.streak.best")).isEqualTo(3);
        assertThat(r.<String>at("$.state")).isEqualTo("ACHIEVED");
    }

    @Test
    @DisplayName("Bỏ lỡ ngày: chuỗi đã đứt hiện 0 (không cần việc chạy lúc nửa đêm), kỷ lục giữ nguyên; đạt lại hôm nay thì chuỗi bắt đầu lại từ 1")
    void streakBreaksAfterMissedDay() {
        var a = newVerifiedAccount();
        reachGoal(a, 4);
        reachGoal(a, 3);

        var idle = today(a);
        assertThat(idle.<Integer>at("$.streak.current")).isZero();
        assertThat(idle.<Integer>at("$.streak.best")).isEqualTo(2);
        assertThat(idle.<Boolean>at("$.streak.atRisk")).as("chuỗi đã đứt, không còn gì để mất").isFalse();

        reachGoal(a, 0);
        var again = today(a);
        assertThat(again.<Integer>at("$.streak.current")).isEqualTo(1);
        assertThat(again.<Integer>at("$.streak.best")).isEqualTo(2);
    }

    @Test
    @DisplayName("Hôm qua đã đạt, hôm nay chưa: chuỗi còn sống và atRisk = true (NOT_STARTED, rồi IN_PROGRESS); đạt hôm nay thì chuỗi 2 và hết nguy cơ")
    void streakAtRiskUntilGoalReachedToday() {
        var a = newVerifiedAccount();
        reachGoal(a, 1);

        var start = today(a);
        assertThat(start.<String>at("$.state")).isEqualTo("NOT_STARTED");
        assertThat(start.<Integer>at("$.streak.current")).isEqualTo(1);
        assertThat(start.<Boolean>at("$.streak.atRisk")).isTrue();

        ai(a, "Chu de", 60, 0);
        var partial = today(a);
        assertThat(partial.<String>at("$.state")).isEqualTo("IN_PROGRESS");
        assertThat(partial.<Boolean>at("$.streak.atRisk")).isTrue();

        ai(a, "Chu de", 540, 0);
        var done = today(a);
        assertThat(done.<String>at("$.state")).isEqualTo("ACHIEVED");
        assertThat(done.<Integer>at("$.streak.current")).isEqualTo(2);
        assertThat(done.<Boolean>at("$.streak.atRisk")).isFalse();
    }

    @Test
    @DisplayName("Hôm qua luyện nhưng chưa đủ mục tiêu thì không có chuỗi")
    void partialYesterdayDoesNotCount() {
        var a = newVerifiedAccount();
        ai(a, "Chu de", 300, 1);

        var r = today(a);

        assertThat(r.<Integer>at("$.streak.current")).isZero();
        assertThat(r.<Integer>at("$.streak.best")).isZero();
        assertThat(r.<String>at("$.state")).isEqualTo("NOT_STARTED");
    }

    @Test
    @DisplayName("Ghi bù ngày cũ SAU ngày mới hơn không làm chuỗi lùi hay đổi ngày gần nhất")
    void backfillDoesNotRewindStreak() {
        var a = newVerifiedAccount();
        reachGoal(a, 0);
        reachGoal(a, 1);

        var r = today(a);

        assertThat(r.<Integer>at("$.streak.current")).isEqualTo(1);
        assertThat(r.<Integer>at("$.streak.best")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select last_goal_date from users where email = ?", LocalDate.class, a.email()))
                .isEqualTo(vnToday());
    }

    // ------------------------------------------------------------------ đổi mục tiêu

    @Test
    @DisplayName("Đổi mục tiêu giữa ngày: hôm nay GIỮ mục tiêu cũ (đạt theo mục tiêu cũ), qua nửa đêm mới dùng mục tiêu mới; chuỗi hôm trước không đổi")
    void goalChangeAppliesFromTomorrow() {
        var a = newVerifiedAccount();
        ai(a, "Chu de", 420, 0);

        var put = api.put("/api/users/me", Json.of("dailyGoalMinutes", 30), a.accessToken());
        assertThat(put.status()).isEqualTo(200);
        assertThat(put.<Integer>at("$.dailyGoalMinutes")).isEqualTo(30);

        var mid = today(a);
        assertThat(mid.<Integer>at("$.goalMinutes")).as("hôm nay vẫn là mục tiêu cũ").isEqualTo(10);
        assertThat(mid.<String>at("$.state")).isEqualTo("IN_PROGRESS");
        ai(a, "Chu de", 180, 0);
        var reached = today(a);
        assertThat(reached.<String>at("$.state")).as("đủ 600 giây là đạt, dù mục tiêu mới là 30 phút").isEqualTo("ACHIEVED");
        assertThat(reached.<Integer>at("$.streak.current")).isEqualTo(1);

        passMidnight();
        var tomorrow = today(a);
        assertThat(tomorrow.<Integer>at("$.goalMinutes")).isEqualTo(30);
        assertThat(tomorrow.<String>at("$.state")).isEqualTo("NOT_STARTED");
        assertThat(tomorrow.<Integer>at("$.streak.current")).isEqualTo(1);
        assertThat(tomorrow.<Boolean>at("$.streak.atRisk")).isTrue();
        assertThat(jdbc.queryForObject("select goal_minutes from daily_activity where user_id = ?", Integer.class, userId(a.email())))
                .as("ngày hôm qua giữ nguyên mục tiêu cũ").isEqualTo(10);
    }

    @Test
    @DisplayName("Đổi mục tiêu khi hôm nay chưa luyện: hôm nay vẫn mục tiêu cũ, đổi lần hai cũng không đổi hôm nay, ngày mai mới là mục tiêu mới nhất")
    void goalChangeBeforeAnyPractice() {
        var a = newVerifiedAccount();

        api.put("/api/users/me", Json.of("dailyGoalMinutes", 15), a.accessToken());
        assertThat(today(a).<Integer>at("$.goalMinutes")).isEqualTo(10);
        api.put("/api/users/me", Json.of("dailyGoalMinutes", 30), a.accessToken());
        assertThat(today(a).<Integer>at("$.goalMinutes")).isEqualTo(10);
        assertThat(today(a).<String>at("$.state")).isEqualTo("NOT_STARTED");

        passMidnight();
        assertThat(today(a).<Integer>at("$.goalMinutes")).isEqualTo(30);
    }

    @Test
    @DisplayName("Sửa hồ sơ không đổi số phút (hoặc gửi lại đúng số cũ) thì không tạo dòng khóa mục tiêu")
    void noLockWhenGoalUnchanged() {
        var a = newVerifiedAccount();

        api.put("/api/users/me", Json.of("displayName", "Ten Moi"), a.accessToken());
        api.put("/api/users/me", Json.of("dailyGoalMinutes", 10), a.accessToken());

        assertThat(rows("daily_activity", a)).isZero();
    }

    // ------------------------------------------------------------------ ranh giới ngày, trùng lặp, đồng thời

    @Test
    @DisplayName("Ranh giới 24:00 giờ Việt Nam: 23:59:59 tính ngày hôm qua, 00:00:00 tính hôm nay; buổi bắt đầu trước nửa đêm, kết thúc sau nửa đêm tính ngày mới")
    void dayBoundaryUsesVietnamTime() {
        var a = newVerifiedAccount();
        long uid = userId(a.email());
        LocalDate today = vnToday();
        Instant beforeMidnight = ZonedDateTime.of(today.minusDays(1), LocalTime.of(23, 59, 59, 500_000_000), VN).toInstant();
        Instant atMidnight = ZonedDateTime.of(today, LocalTime.MIDNIGHT, VN).toInstant();
        Instant crossing = ZonedDateTime.of(today, LocalTime.of(0, 10), VN).toInstant();

        assertThat(practice.record(new Practice(uid, Kind.AI, "T1", null, 60, beforeMidnight, "b-1"))).isTrue();
        assertThat(practice.record(new Practice(uid, Kind.AI, "T2", null, 60, atMidnight, "b-2"))).isTrue();
        assertThat(practice.record(new Practice(uid, Kind.AI, "T3", null, 900, crossing, "b-3"))).isTrue();

        assertThat(jdbc.queryForObject("select activity_date from practice_log where source_ref = 'b-1'", LocalDate.class))
                .isEqualTo(today.minusDays(1));
        assertThat(jdbc.queryForObject("select activity_date from practice_log where source_ref = 'b-2'", LocalDate.class)).isEqualTo(today);
        assertThat(jdbc.queryForObject("select activity_date from practice_log where source_ref = 'b-3'", LocalDate.class))
                .as("tính theo lúc KẾT THÚC").isEqualTo(today);
    }

    @Test
    @DisplayName("Ghi lại cùng một buổi (cùng mã buổi gốc) hai lần chỉ cộng một lần; người khác dùng cùng mã buổi gốc vẫn được tính riêng")
    void sameSessionCountedOnce() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        long ua = userId(a.email());
        long ub = userId(b.email());
        Instant now = Instant.now();

        assertThat(practice.record(new Practice(ua, Kind.AI, "T", null, 100, now, "session-1"))).isTrue();
        assertThat(practice.record(new Practice(ua, Kind.AI, "T", null, 100, now, "session-1"))).isFalse();
        assertThat(practice.record(new Practice(ub, Kind.HUMAN, null, ua, 100, now, "session-1"))).as("mỗi người một dòng cùng mã gốc").isTrue();

        assertThat(today(a).<Number>at("$.doneSeconds").longValue()).isEqualTo(100);
        assertThat(rows("practice_log", a)).isEqualTo(1);
        assertThat(today(b).<Number>at("$.doneSeconds").longValue()).isEqualTo(100);
    }

    @Test
    @DisplayName("8 buổi kết thúc CÙNG LÚC vượt qua mục tiêu: cộng đủ, chuỗi tăng đúng một lần (3 vòng lặp để bắt lỗi chạy đua)")
    void concurrentSessionsCountOnceAndAdvanceStreakOnce() throws Exception {
        for (int round = 0; round < 3; round++) {
            var a = newVerifiedAccount();
            long uid = userId(a.email());
            ExecutorService pool = Executors.newFixedThreadPool(8);
            try {
                List<Callable<Boolean>> jobs = new ArrayList<>();
                for (int i = 0; i < 8; i++) {
                    String ref = "c-" + round + "-" + i;
                    jobs.add(() -> practice.record(new Practice(uid, Kind.AI, "Chu de", null, 100, Instant.now(), ref)));
                }
                for (Future<Boolean> f : pool.invokeAll(jobs)) {
                    assertThat(f.get()).isTrue();
                }
            } finally {
                pool.shutdownNow();
            }

            var r = today(a);
            assertThat(r.<Number>at("$.doneSeconds").longValue()).as("vòng %d", round).isEqualTo(800);
            assertThat(r.<String>at("$.state")).isEqualTo("ACHIEVED");
            assertThat(r.<Integer>at("$.streak.current")).as("chuỗi chỉ tăng một lần trong ngày").isEqualTo(1);
            assertThat(rows("practice_log", a)).isEqualTo(8);
        }
    }

    // ------------------------------------------------------------------ dữ liệu của người khác, người kia xóa tài khoản

    @Test
    @DisplayName("Dữ liệu luyện tập là của riêng từng người: người khác vẫn NOT_STARTED, không thấy buổi nào")
    void usersAreIsolated() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        reachGoal(a, 0);

        var r = today(b);

        assertThat(r.<String>at("$.state")).isEqualTo("NOT_STARTED");
        assertThat(r.<List<Object>>at("$.sessions")).isEmpty();
        assertThat(r.<Integer>at("$.streak.current")).isZero();
    }

    @Test
    @DisplayName("Người cùng luyện xóa tài khoản: buổi luyện vẫn còn, peer = null (không lỗi 500)")
    void peerDeletedKeepsSession() {
        var a = newVerifiedAccount();
        var linh = newVerifiedAccount();
        human(a, linh, 120, 0);
        jdbc.update("delete from users where id = ?", userId(linh.email()));

        var r = today(a);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.sessions[0].kind")).isEqualTo("HUMAN");
        assertThat(r.<Object>at("$.sessions[0].peer")).isNull();
        assertThat(r.<Number>at("$.doneSeconds").longValue()).isEqualTo(120);
    }

    // ------------------------------------------------------------------ API thử

    @Test
    @DisplayName("DELETE /api/dev/practice xóa sạch dữ liệu luyện tập và chuỗi của chính mình, không đụng người khác")
    void resetClearsOnlyMine() {
        var a = newVerifiedAccount();
        var b = newVerifiedAccount();
        reachGoal(a, 1);
        reachGoal(a, 0);
        reachGoal(b, 0);

        var del = api.delete("/api/dev/practice", a.accessToken());

        assertThat(del.status()).isEqualTo(204);
        var r = today(a);
        assertThat(r.<String>at("$.state")).isEqualTo("NOT_STARTED");
        assertThat(r.<Integer>at("$.streak.current")).isZero();
        assertThat(r.<Integer>at("$.streak.best")).isZero();
        assertThat(rows("practice_log", a)).isZero();
        assertThat(today(b).<String>at("$.state")).isEqualTo("ACHIEVED");
    }

    @Test
    @DisplayName("Dữ liệu thử sai bị từ chối: loại lạ, AI thiếu chủ đề, người thiếu peerId, tự luyện với mình, người không có, seconds ngoài 1..7200, daysAgo ngoài 0..60")
    void devValidation() {
        var a = newVerifiedAccount();
        long unverified = jdbc.queryForObject("insert into users (email, password_hash, display_name, level, email_verified)"
                + " values ('chua-xac-nhan@example.com', 'x', 'Chua xac nhan', 'B1', false) returning id", Long.class);
        String me = String.valueOf(userId(a.email()));

        assertThat(dev(a, Json.of("kind", "ROBOT", "topic", "x", "seconds", 60)).status()).isEqualTo(400);
        assertThat(dev(a, Json.of("seconds", 60)).status()).isEqualTo(400);
        assertThat(dev(a, Json.of("kind", "AI", "seconds", 60)).code()).isEqualTo("VALIDATION_ERROR");
        assertThat(dev(a, Json.of("kind", "AI", "topic", "  ", "seconds", 60)).status()).isEqualTo(400);
        assertThat(dev(a, Json.of("kind", "HUMAN", "seconds", 60)).code()).isEqualTo("VALIDATION_ERROR");
        assertThat(dev(a, "{\"kind\":\"HUMAN\",\"peerId\":" + me + ",\"seconds\":60}").status()).isEqualTo(400);
        assertThat(dev(a, "{\"kind\":\"HUMAN\",\"peerId\":999999,\"seconds\":60}").status()).isEqualTo(404);
        assertThat(dev(a, "{\"kind\":\"HUMAN\",\"peerId\":" + unverified + ",\"seconds\":60}").status()).isEqualTo(404);
        assertThat(dev(a, Json.of("kind", "AI", "topic", "x", "seconds", 0)).status()).isEqualTo(400);
        assertThat(dev(a, Json.of("kind", "AI", "topic", "x", "seconds", 7201)).status()).isEqualTo(400);
        assertThat(dev(a, Json.of("kind", "AI", "topic", "x", "seconds", 60, "daysAgo", -1)).status()).isEqualTo(400);
        assertThat(dev(a, Json.of("kind", "AI", "topic", "x", "seconds", 60, "daysAgo", 61)).status()).isEqualTo(400);
        assertThat(dev(a, Json.of("kind", "AI", "topic", "x".repeat(101), "seconds", 60)).status()).isEqualTo(400);
        assertThat(rows("practice_log", a)).as("lỗi thì không ghi gì").isZero();
    }

    @Test
    @DisplayName("Công tắc tắt (mặc định ngoài môi trường dev): cả hai API thử trả 403 FEATURE_DISABLED và không ghi gì; API đọc vẫn dùng được")
    void devToolsDisabled() {
        var a = newVerifiedAccount();
        ReflectionTestUtils.setField(devPractice, "enabled", false);
        try {
            var post = ai(a, "Chu de", 600, 0);
            var del = api.delete("/api/dev/practice", a.accessToken());

            assertThat(post.status()).isEqualTo(403);
            assertThat(post.code()).isEqualTo("FEATURE_DISABLED");
            assertThat(del.status()).isEqualTo(403);
            assertThat(rows("practice_log", a)).isZero();
            assertThat(today(a).status()).isEqualTo(200);
        } finally {
            ReflectionTestUtils.setField(devPractice, "enabled", true);
        }
    }

    // ------------------------------------------------------------------ đăng nhập

    @Test
    @DisplayName("Không có token: cả ba API đều 401")
    void requiresLogin() {
        assertThat(api.get("/api/goals/today").status()).isEqualTo(401);
        assertThat(api.post("/api/dev/practice", Json.of("kind", "AI", "topic", "x", "seconds", 60)).status()).isEqualTo(401);
        assertThat(api.send("DELETE", "/api/dev/practice", null, null, java.util.Map.of()).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("Mã buổi gốc trùng giữa dev gọi liên tiếp không xảy ra: mỗi lần gọi API thử là một buổi riêng (3 lần = 3 dòng)")
    void everyDevCallIsSeparateSession() {
        var a = newVerifiedAccount();

        for (int i = 0; i < 3; i++) {
            assertThat(ai(a, "Chu de", 40, 0).<Boolean>at("$.counted")).isTrue();
        }

        assertThat(rows("practice_log", a)).isEqualTo(3);
        assertThat(today(a).<Number>at("$.doneSeconds").longValue()).isEqualTo(120);
    }
}

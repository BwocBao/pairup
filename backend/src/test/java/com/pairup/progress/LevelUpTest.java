package com.pairup.progress;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.progress.service.GoalCalendar;
import com.pairup.progress.service.LevelUpService;
import com.pairup.support.Api;
import com.pairup.support.IntegrationTest;
import com.pairup.support.Json;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Tự nâng trình độ: đủ ba điều kiện (phút, chuỗi ngày, điểm AI) VÀ đã cách lần đổi trình độ gần nhất đủ 14 ngày thì nâng đúng MỘT mức.
 * Mỗi điều kiện được thử riêng bằng một người "thiếu đúng điều kiện đó", để biết test không đỏ/xanh nhầm vì điều kiện khác.
 * Dữ liệu luyện dựng bằng API thử /api/dev/practice (đi qua PracticeService thật) và SQL cho điểm AI.
 */
class LevelUpTest extends IntegrationTest {

    @Autowired LevelUpService levelUp;
    @Autowired GoalCalendar calendar;

    // ------------------------------------------------------------------ hàm hỗ trợ

    /** Người dùng ở trình độ {@code level}, đổi trình độ lần cuối {@code changedDaysAgo} ngày trước. */
    private Account learner(String level, int changedDaysAgo) {
        Account a = newVerifiedAccount();
        jdbc.update("update users set level = ?, level_changed_at = now() - (? * interval '1 day') where email = ?", level, changedDaysAgo, a.email());
        return a;
    }

    private void practice(Account a, int seconds, int daysAgo) {
        Api.Resp r = api.post("/api/dev/practice", Json.of("kind", "AI", "topic", "Chu de", "seconds", seconds, "daysAgo", daysAgo), a.accessToken());
        assertThat(r.status()).as(r.body()).isEqualTo(200);
    }

    /** {@code n} ngày liên tiếp (từ {@code n} ngày trước đến hôm qua), mỗi ngày {@code seconds} giây. 8 ngày x 3600 giây = 480 phút (đủ cho B2: 450). */
    private void consecutiveDays(Account a, int n, int seconds) {
        for (int daysAgo = n; daysAgo >= 1; daysAgo--) {
            practice(a, seconds, daysAgo);
        }
    }

    /** Người đủ phút và chuỗi ngày để lên B2 (480 phút, 8 ngày liên tiếp), chưa có điểm AI. */
    private Account readyExceptScore(String level, int changedDaysAgo) {
        Account a = learner(level, changedDaysAgo);
        consecutiveDays(a, 8, 3600);
        return a;
    }

    private String scenario() {
        return jdbc.queryForObject("select id from scenario order by id limit 1", String.class);
    }

    /** Thêm một buổi AI ENDED bắt đầu {@code hoursAgo} giờ trước kèm nhận xét. {@code score} null nghĩa là không có điểm. */
    private UUID session(Account a, String feedbackStatus, Integer score, boolean countsForLevel, int hoursAgo) {
        UUID id = UUID.randomUUID();
        Instant start = Instant.now().minusSeconds(hoursAgo * 3600L);
        jdbc.update("insert into ai_session (id, user_id, scenario_id, scenario_level, user_level_at_start, counts_for_level, mode, correction_mode, status, started_at, ended_at)"
                        + " values (?, ?, ?, 'B1', 'B1', ?, 'TURN', 'END', 'ENDED', ?, ?)",
                id, userId(a.email()), scenario(), countsForLevel, Timestamp.from(start), Timestamp.from(start.plusSeconds(600)));
        jdbc.update("insert into ai_feedback (session_id, status, score_total, score_version) values (?, ?, ?, 'v1')", id, feedbackStatus, score);
        return id;
    }

    private void scoredSessions(Account a, int count, int score) {
        for (int i = 0; i < count; i++) {
            session(a, "OK", score, true, i + 1);
        }
    }

    private String level(Account a) {
        return jdbc.queryForObject("select level from users where email = ?", String.class, a.email());
    }

    private int autoSteps(Account a) {
        return jdbc.queryForObject("select count(*) from level_history where user_id = ? and reason = 'AUTO'", Integer.class, userId(a.email()));
    }

    private Optional<LevelUpService.LevelUp> evaluate(Account a) {
        return levelUp.evaluate(userId(a.email()), null);
    }

    private void assertNoLevelUp(Account a, String levelBefore) {
        assertThat(evaluate(a)).as("chưa được nâng").isEmpty();
        assertThat(level(a)).isEqualTo(levelBefore);
        assertThat(autoSteps(a)).isZero();
    }

    // ------------------------------------------------------------------ đủ điều kiện

    @Test
    @DisplayName("Đủ ba điều kiện và đã quá 14 ngày: nâng B1 lên B2, ghi lịch sử, thông báo LEVEL_UP, mốc đổi trình độ được đặt lại")
    void levelsUpWhenEverythingIsMet() {
        Account a = readyExceptScore("B1", 30);
        scoredSessions(a, 10, 85);

        Optional<LevelUpService.LevelUp> result = evaluate(a);

        assertThat(result).isPresent();
        assertThat(result.get().fromLevel()).isEqualTo("B1");
        assertThat(result.get().toLevel()).isEqualTo("B2");
        assertThat(level(a)).isEqualTo("B2");
        assertThat(jdbc.queryForObject("select level_changed_at > now() - interval '1 minute' from users where email = ?", Boolean.class, a.email()))
                .as("các điều kiện tính lại từ đầu").isTrue();
        Map<String, Object> step = jdbc.queryForMap("select from_level, to_level, reason from level_history where user_id = ? and reason = 'AUTO'", userId(a.email()));
        assertThat(step).containsEntry("from_level", "B1").containsEntry("to_level", "B2");
        assertThat(jdbc.queryForObject("select payload::text from notification where user_id = ? and type = 'LEVEL_UP'", String.class, userId(a.email())))
                .contains("\"from_level\": \"B1\"").contains("\"to_level\": \"B2\"");
    }

    @Test
    void theNotificationListShowsTheLevelUpWithFromAndTo() {
        Account a = readyExceptScore("B1", 30);
        scoredSessions(a, 10, 85);
        evaluate(a);

        Api.Resp r = api.get("/api/notifications", a.accessToken());

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.items[0].type")).isEqualTo("LEVEL_UP");
        assertThat(r.<String>at("$.items[0].fromLevel")).isEqualTo("B1");
        assertThat(r.<String>at("$.items[0].toLevel")).isEqualTo("B2");
        assertThat(r.<Object>at("$.items[0].actor")).isNull();
        assertThat(r.<Boolean>at("$.items[0].read")).isFalse();
        Api.Resp history = api.get("/api/users/me/level-history", a.accessToken());
        assertThat(history.<String>at("$.currentLevel")).isEqualTo("B2");
        assertThat(history.<List<String>>at("$.entries[*].reason")).containsExactly("INITIAL", "AUTO");
    }

    @Test
    void evaluatingAgainRightAfterDoesNothing() {
        Account a = readyExceptScore("B1", 30);
        scoredSessions(a, 10, 85);

        assertThat(evaluate(a)).isPresent();
        assertThat(evaluate(a)).isEmpty();
        assertThat(evaluate(a)).isEmpty();

        assertThat(level(a)).isEqualTo("B2");
        assertThat(autoSteps(a)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from notification where user_id = ? and type = 'LEVEL_UP'", Integer.class, userId(a.email()))).isEqualTo(1);
    }

    @Test
    void onlyOneStepEvenWhenTheNextOneIsAlsoMet() {
        Account a = readyExceptScore("A1", 30);        // lên A2 cần 150 phút, có 480: cũng đủ cho cả A2 lẫn B1 nếu nâng liền hai bậc
        scoredSessions(a, 10, 95);

        assertThat(evaluate(a).orElseThrow().toLevel()).isEqualTo("A2");
        assertThat(level(a)).isEqualTo("A2");
        assertThat(evaluate(a)).as("điều kiện tính lại từ đầu, và phải chờ 14 ngày").isEmpty();
    }

    @Test
    void averageExactlyAtTheThresholdIsEnough() {
        Account a = readyExceptScore("B1", 30);
        scoredSessions(a, 10, 80);                    // 800 / 10 = 80 đúng ngưỡng

        assertThat(evaluate(a)).isPresent();
    }

    @Test
    void onlyTheMostRecentTenSessionsCount() {
        Account a = readyExceptScore("B1", 30);
        for (int i = 0; i < 5; i++) {
            session(a, "OK", 10, true, 100 + i);       // 5 buổi cũ điểm rất thấp
        }
        scoredSessions(a, 10, 85);                    // 10 buổi gần nhất điểm tốt

        assertThat(evaluate(a)).as("5 buổi cũ ngoài 10 buổi gần nhất không kéo điểm xuống").isPresent();
    }

    @Test
    void deletedSessionsStillCount() {
        Account a = readyExceptScore("B1", 30);
        scoredSessions(a, 10, 85);
        jdbc.update("update ai_session set deleted_at = now() where user_id = ?", userId(a.email()));

        assertThat(evaluate(a)).as("xóa buổi không được dùng để làm lại điểm hay tụt điều kiện").isPresent();
    }

    // ------------------------------------------------------------------ thiếu đúng một điều kiện

    @Test
    void notEnoughMinutes() {
        Account a = learner("B1", 30);
        consecutiveDays(a, 8, 600);                    // 8 ngày liên tiếp (chuỗi đủ) nhưng chỉ 80 phút
        scoredSessions(a, 10, 90);

        assertNoLevelUp(a, "B1");
    }

    @Test
    void dailyCapStopsOneHugeDayFromProvidingTheMinutes() {
        Account a = learner("B1", 30);
        consecutiveDays(a, 7, 600);                    // chuỗi đủ 7 ngày, 70 phút
        practice(a, 7200, 0);                          // hôm nay nói 2 giờ (tối đa API thử cho một lần): chỉ tính 60 phút (tổng 130 phút, chưa đủ 450)
        scoredSessions(a, 10, 90);

        assertNoLevelUp(a, "B1");
    }

    @Test
    void notEnoughConsecutiveDays() {
        Account a = learner("B1", 30);
        for (int daysAgo = 15; daysAgo >= 1; daysAgo -= 2) {
            practice(a, 3600, daysAgo);                // 8 ngày cách quãng (480 phút) nhưng chuỗi dài nhất chỉ 1 ngày
        }
        scoredSessions(a, 10, 90);

        assertNoLevelUp(a, "B1");
    }

    @Test
    void notEnoughScoredSessions() {
        Account a = readyExceptScore("B1", 30);
        scoredSessions(a, 9, 95);                      // điểm cao nhưng mới 9 buổi

        assertNoLevelUp(a, "B1");
    }

    @Test
    void averageBelowTheThreshold() {
        Account a = readyExceptScore("B1", 30);
        scoredSessions(a, 10, 79);                     // 790 / 10 = 79 < 80

        assertNoLevelUp(a, "B1");
    }

    @Test
    void sessionsOnEasierTopicsDoNotCount() {
        Account a = readyExceptScore("B1", 30);
        for (int i = 0; i < 10; i++) {
            session(a, "OK", 95, false, i + 1);        // chủ đề dễ hơn trình độ: không tính vào điểm
        }

        assertNoLevelUp(a, "B1");
    }

    @Test
    void sessionsWithoutAScoreDoNotCount() {
        Account a = readyExceptScore("B1", 30);
        for (int i = 0; i < 10; i++) {
            session(a, i % 2 == 0 ? "INSUFFICIENT" : "FAILED", null, true, i + 1);
        }

        assertNoLevelUp(a, "B1");
    }

    @Test
    void sessionsFromBeforeTheLastLevelChangeDoNotCount() {
        Account a = readyExceptScore("B1", 30);
        for (int i = 0; i < 10; i++) {
            session(a, "OK", 95, true, 24 * 40 + i);   // cách đây 40 ngày, trước mốc đổi trình độ (30 ngày trước)
        }

        assertNoLevelUp(a, "B1");
    }

    @Test
    @DisplayName("Đủ ba điều kiện nhưng mới đổi trình độ cách đây 10 ngày (dưới 14): chưa được nâng; đủ 14 ngày thì nâng")
    void waitsFourteenDaysBetweenLevelUps() {
        Account a = readyExceptScore("B1", 10);
        scoredSessions(a, 10, 90);

        assertNoLevelUp(a, "B1");

        jdbc.update("update users set level_changed_at = now() - interval '15 days' where email = ?", a.email());
        assertThat(evaluate(a)).isPresent();
        assertThat(level(a)).isEqualTo("B2");
    }

    @Test
    void theHighestLevelNeverMoves() {
        Account a = readyExceptScore("C2", 30);
        scoredSessions(a, 10, 99);

        assertNoLevelUp(a, "C2");
    }

    @Test
    void unknownUserIsIgnored() {
        assertThat(levelUp.evaluate(987654321L, null)).isEmpty();
    }

    // ------------------------------------------------------------------ đồng thời

    @Test
    @DisplayName("Nhiều lần đánh giá cùng lúc cho một người: chỉ nâng ĐÚNG MỘT lần")
    void concurrentEvaluationsLevelUpOnce() throws Exception {
        Account a = readyExceptScore("B1", 30);
        scoredSessions(a, 10, 90);
        ExecutorService pool = Executors.newFixedThreadPool(6);
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<Optional<LevelUpService.LevelUp>>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < 6; i++) {
                futures.add(pool.submit(() -> {
                    go.await();
                    return evaluate(a);
                }));
            }
            go.countDown();
            int raised = 0;
            for (Future<Optional<LevelUpService.LevelUp>> f : futures) {
                if (f.get(60, TimeUnit.SECONDS).isPresent()) {
                    raised++;
                }
            }
            assertThat(raised).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }

        assertThat(level(a)).isEqualTo("B2");
        assertThat(autoSteps(a)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from notification where user_id = ? and type = 'LEVEL_UP'", Integer.class, userId(a.email()))).isEqualTo(1);
    }

    // ------------------------------------------------------------------ thông báo đẩy

    @Test
    void anOfflineUserGetsAPushWithTheOldAndNewLevel() {
        Account a = readyExceptScore("B1", 30);
        scoredSessions(a, 10, 85);
        assertThat(api.post("/api/notifications/register-token", Json.of("fcmToken", "token-levelup-1"), a.accessToken()).status()).isEqualTo(204);

        evaluate(a);
        awaitPushIdle();

        List<com.pairup.support.CapturingPushSender.Sent> sent = push.to("token-levelup-1", "LEVEL_UP");
        assertThat(sent).hasSize(1);
        assertThat(sent.get(0).data()).containsEntry("fromLevel", "B1").containsEntry("toLevel", "B2");
        assertThat(sent.get(0).urgent()).isFalse();
    }

    @Test
    void noPushWhenNothingChanged() {
        Account a = learner("B1", 30);
        assertThat(api.post("/api/notifications/register-token", Json.of("fcmToken", "token-levelup-2"), a.accessToken()).status()).isEqualTo(204);

        evaluate(a);
        awaitPushIdle();

        assertThat(push.to("token-levelup-2", "LEVEL_UP")).isEmpty();
    }

    // ------------------------------------------------------------------ màn Tiến bộ dùng cùng cách đo

    @Test
    @DisplayName("Màn Tiến bộ: điểm trung bình 90 trên 5 buổi (cần 10) = 100% x 50% = 50%; còn thiếu 5 buổi; mốc sớm nhất được nâng = mốc đổi trình độ + 14 ngày")
    void progressScreenShowsTheScoreCondition() {
        Account a = learner("B1", 30);
        scoredSessions(a, 5, 90);

        Api.Resp r = api.get("/api/progress", a.accessToken());

        assertThat(r.<Integer>at("$.level.score.current")).isEqualTo(90);
        assertThat(r.<Integer>at("$.level.score.required")).isEqualTo(80);
        assertThat(r.<Integer>at("$.level.score.percent")).isEqualTo(50);
        assertThat(r.<Integer>at("$.level.scoreSessions.current")).isEqualTo(5);
        assertThat(r.<Integer>at("$.level.scoreSessions.required")).isEqualTo(10);
        assertThat(r.<Integer>at("$.level.scoreSessions.percent")).isEqualTo(50);
        Instant since = Instant.parse(r.at("$.level.since"));
        assertThat(Instant.parse(r.at("$.level.nextEligibleAt"))).isEqualTo(since.plus(java.time.Duration.ofDays(14)));
    }

    @Test
    void progressScreenScoreBelowTheThresholdScalesDown() {
        Account a = learner("B1", 30);
        scoredSessions(a, 10, 40);                     // trung bình 40 so với 80: một nửa

        Api.Resp r = api.get("/api/progress", a.accessToken());

        assertThat(r.<Integer>at("$.level.score.current")).isEqualTo(40);
        assertThat(r.<Integer>at("$.level.score.percent")).isEqualTo(50);
        assertThat(r.<Integer>at("$.level.scoreSessions.percent")).isEqualTo(100);
    }

    @Test
    void theProgressScreenAndTheLevelUpDecisionAgree() {
        Account a = readyExceptScore("B1", 30);
        scoredSessions(a, 10, 85);

        Api.Resp before = api.get("/api/progress", a.accessToken());
        assertThat(before.<Integer>at("$.level.percent")).as("cả ba điều kiện đầy").isEqualTo(100);
        assertThat(evaluate(a)).isPresent();

        Api.Resp after = api.get("/api/progress", a.accessToken());
        assertThat(after.<String>at("$.level.currentLevel")).isEqualTo("B2");
        assertThat(after.<String>at("$.level.nextLevel")).isEqualTo("C1");
        assertThat(after.<Integer>at("$.level.minutes.current")).as("tính lại từ đầu").isZero();
        assertThat(after.<Integer>at("$.level.scoreSessions.current")).isZero();
    }
}

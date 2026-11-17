package com.pairup.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.pairup.ai.service.AiQuota;
import com.pairup.ai.service.AiSessionService;
import com.pairup.support.AdminTestBase;
import com.pairup.support.Api;
import com.pairup.support.Json;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Vòng đời buổi luyện với gia sư AI: bắt đầu (kiểm tra dữ liệu, một buổi đang chạy, "bận", hạn mức theo ngày), kết thúc, lịch sử có phân trang,
 * xem lại, xóa mềm, tự đóng buổi bị bỏ quên, và khóa tài khoản. Gọi API THẬT qua HTTP, Redis và PostgreSQL thật.
 *
 * Hạn mức trong test là 3 buổi mỗi ngày (xem IntegrationTest); mỗi test bắt đầu với Redis trống nên bộ đếm về 0.
 */
class AiSessionTest extends AdminTestBase {

    @Autowired AiSessionService sessions;
    @Autowired AiQuota quota;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;

    // ------------------------------------------------------------------ hàm hỗ trợ

    private String scenarioAt(String level) {
        return jdbc.queryForObject("select id from scenario where level = ? and active order by id limit 1", String.class, level);
    }

    private Api.Resp start(Account who, String scenario) {
        return api.post("/api/ai/sessions", Json.of("scenario", scenario), who.accessToken());
    }

    private String startOk(Account who) {
        Api.Resp r = start(who, scenarioAt("B1"));
        assertThat(r.status()).as(r.body()).isEqualTo(201);
        return r.at("$.session.id");
    }

    private Api.Resp end(Account who, String id) {
        return api.post("/api/ai/sessions/" + id + "/end", null, who.accessToken());
    }

    private Api.Resp list(Account who, String query) {
        return api.get("/api/ai/sessions" + query, who.accessToken());
    }

    private void addTurn(String sessionId, int index, double seconds, String learner, String reply) {
        jdbc.update("insert into ai_turn (session_id, turn_index, learner_text, ai_reply, speaking_seconds, correction) values (?::uuid, ?, ?, ?, ?, ?::jsonb)",
                sessionId, index, learner, reply, seconds, "{\"has_error\":true,\"corrected\":\"I went\"}");
    }

    private String statusOf(String sessionId) {
        return jdbc.queryForObject("select status from ai_session where id = ?::uuid", String.class, sessionId);
    }

    /** Tạo buổi ENDED đã có từ trước (bắt đầu {@code minutesAgo} phút trước) bằng SQL, để dựng lịch sử với giờ chủ động. */
    private String endedSession(Account who, int minutesAgo) {
        UUID id = UUID.randomUUID();
        Instant start = Instant.now().minus(Duration.ofMinutes(minutesAgo));
        jdbc.update("insert into ai_session (id, user_id, scenario_id, scenario_level, user_level_at_start, counts_for_level, mode, correction_mode, status, started_at, ended_at)"
                        + " values (?, ?, ?, 'B1', 'B1', true, 'TURN', 'END', 'ENDED', ?, ?)",
                id, userId(who.email()), scenarioAt("B1"), Timestamp.from(start), Timestamp.from(start.plusSeconds(60)));
        return id.toString();
    }

    // ------------------------------------------------------------------ bắt đầu buổi

    @Test
    void startReturnsSessionOpeningLineAndRemainingQuota() {
        Account me = newVerifiedAccount();
        String scenario = scenarioAt("B1");

        Api.Resp r = api.post("/api/ai/sessions", Json.of("scenario", scenario, "correctionMode", "IMMEDIATE", "mode", "TURN"), me.accessToken());

        assertThat(r.status()).as(r.body()).isEqualTo(201);
        assertThat(r.<String>at("$.session.status")).isEqualTo("ACTIVE");
        assertThat(r.<String>at("$.session.scenarioId")).isEqualTo(scenario);
        assertThat(r.<String>at("$.session.scenarioTitle")).isNotBlank();
        assertThat(r.<String>at("$.session.scenarioLevel")).isEqualTo("B1");
        assertThat(r.<String>at("$.session.mode")).isEqualTo("TURN");
        assertThat(r.<String>at("$.session.correctionMode")).isEqualTo("IMMEDIATE");
        assertThat(r.<Boolean>at("$.session.countsForLevel")).isTrue();
        assertThat(r.<Integer>at("$.session.turnCount")).isZero();
        assertThat(r.<String>at("$.session.endedAt") == null).isTrue();
        assertThat(r.<String>at("$.openingLine")).isNotBlank();
        assertThat(r.<List<String>>at("$.suggestedPhrases")).hasSizeBetween(3, 5);
        assertThat(r.<Integer>at("$.remainingToday")).isEqualTo(2);
        Object row = jdbc.queryForMap("select user_id, user_level_at_start, scenario_level from ai_session where id = ?::uuid", r.<String>at("$.session.id"));
        assertThat(row.toString()).contains("user_level_at_start=B1");
    }

    @Test
    void optionalFieldsDefaultToTurnModeAndEndCorrection() {
        Account me = newVerifiedAccount();

        Api.Resp r = start(me, scenarioAt("B1"));

        assertThat(r.<String>at("$.session.mode")).isEqualTo("TURN");
        assertThat(r.<String>at("$.session.correctionMode")).isEqualTo("END");
    }

    @Test
    void countsForLevelIsFalseWhenTheScenarioIsEasierThanTheUser() {
        Account me = newVerifiedAccount();   // trình độ B1
        Api.Resp easier = start(me, scenarioAt("A2"));
        assertThat(easier.<Boolean>at("$.session.countsForLevel")).isFalse();
        end(me, easier.at("$.session.id"));

        Api.Resp same = start(me, scenarioAt("B1"));
        assertThat(same.<Boolean>at("$.session.countsForLevel")).isTrue();
        end(me, same.at("$.session.id"));

        Api.Resp harder = start(me, scenarioAt("C1"));
        assertThat(harder.<Boolean>at("$.session.countsForLevel")).isTrue();
    }

    @Test
    void invalidRequestsAreRejectedAndDoNotCostQuota() {
        Account me = newVerifiedAccount();
        String ok = scenarioAt("B1");

        assertThat(api.post("/api/ai/sessions", "{}", me.accessToken()).code()).isEqualTo("VALIDATION_ERROR");
        assertThat(api.post("/api/ai/sessions", Json.of("scenario", "  "), me.accessToken()).code()).isEqualTo("VALIDATION_ERROR");
        assertThat(api.post("/api/ai/sessions", Json.of("scenario", ok, "correctionMode", "SOMETIMES"), me.accessToken()).code()).isEqualTo("VALIDATION_ERROR");
        assertThat(api.post("/api/ai/sessions", Json.of("scenario", ok, "mode", "SHOUT"), me.accessToken()).code()).isEqualTo("VALIDATION_ERROR");
        Api.Resp handsfree = api.post("/api/ai/sessions", Json.of("scenario", ok, "mode", "HANDSFREE"), me.accessToken());
        assertThat(handsfree.status()).isEqualTo(400);
        assertThat(handsfree.code()).isEqualTo("MODE_NOT_SUPPORTED");
        assertThat(api.post("/api/ai/sessions", "khong phai json", me.accessToken()).status()).isEqualTo(400);

        assertThat(jdbc.queryForObject("select count(*) from ai_session", Integer.class)).isZero();
        assertThat(start(me, ok).<Integer>at("$.remainingToday")).as("bị từ chối thì không trừ hạn mức").isEqualTo(2);
    }

    @Test
    void unknownOrHiddenScenarioIs404AndDoesNotCostQuota() {
        Account me = newVerifiedAccount();
        String hidden = scenarioAt("B1");
        jdbc.update("update scenario set active = false where id = ?", hidden);
        try {
            Api.Resp missing = start(me, "khong_co_chu_de_nay");
            assertThat(missing.status()).isEqualTo(404);
            assertThat(missing.code()).isEqualTo("SCENARIO_NOT_FOUND");
            assertThat(start(me, hidden).code()).isEqualTo("SCENARIO_NOT_FOUND");

            Api.Resp ok = start(me, scenarioAt("B2"));
            assertThat(ok.<Integer>at("$.remainingToday")).as("404 không trừ hạn mức").isEqualTo(2);
        } finally {
            jdbc.update("update scenario set active = true where id = ?", hidden);
        }
    }

    @Test
    void startRequiresLogin() {
        assertThat(api.post("/api/ai/sessions", Json.of("scenario", scenarioAt("B1"))).status()).isEqualTo(401);
        assertThat(api.get("/api/ai/sessions").status()).isEqualTo(401);
    }

    // ------------------------------------------------------------------ một buổi đang chạy, "bận"

    @Test
    void secondStartWhileActiveIs409AndDoesNotCostQuota() {
        Account me = newVerifiedAccount();
        String first = startOk(me);

        Api.Resp second = start(me, scenarioAt("B2"));

        assertThat(second.status()).isEqualTo(409);
        assertThat(second.code()).isEqualTo("AI_SESSION_ACTIVE");
        assertThat(jdbc.queryForObject("select count(*) from ai_session where user_id = ? and status = 'ACTIVE'", Integer.class, userId(me.email()))).isEqualTo(1);
        end(me, first);
        assertThat(start(me, scenarioAt("B2")).<Integer>at("$.remainingToday")).as("lần 409 không bị trừ: đã dùng 2 buổi nên còn 1").isEqualTo(1);
    }

    @Test
    void concurrentStartsCreateExactlyOneSession() throws Exception {
        Account me = newVerifiedAccount();
        String scenario = scenarioAt("B1");
        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<Api.Resp>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    go.await();
                    return start(me, scenario);
                }));
            }
            go.countDown();
            int created = 0;
            int conflicts = 0;
            for (Future<Api.Resp> f : futures) {
                Api.Resp r = f.get(30, TimeUnit.SECONDS);
                if (r.status() == 201) {
                    created++;
                } else {
                    assertThat(r.status()).as(r.body()).isEqualTo(409);
                    assertThat(r.code()).isEqualTo("AI_SESSION_ACTIVE");
                    conflicts++;
                }
            }
            assertThat(created).isEqualTo(1);
            assertThat(conflicts).isEqualTo(threads - 1);
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject("select count(*) from ai_session where user_id = ?", Integer.class, userId(me.email()))).isEqualTo(1);
        end(me, jdbc.queryForObject("select id::text from ai_session where user_id = ?", String.class, userId(me.email())));
        assertThat(start(me, scenario).<Integer>at("$.remainingToday")).as("chỉ một buổi bị trừ hạn mức trước đó").isEqualTo(1);
    }

    @Test
    void waitingInTheMatchQueueMakesAiStartFailWithUserBusy() {
        Account me = newVerifiedAccount();
        assertThat(api.post("/api/match/join", null, me.accessToken()).status()).isEqualTo(200);

        Api.Resp r = start(me, scenarioAt("B1"));

        assertThat(r.status()).isEqualTo(409);
        assertThat(r.code()).isEqualTo("USER_BUSY");
        api.post("/api/match/leave", null, me.accessToken());
        assertThat(start(me, scenarioAt("B1")).status()).as("rảnh rồi thì bắt đầu được, và lần USER_BUSY không bị trừ hạn mức").isEqualTo(201);
    }

    @Test
    void whileInAiSessionJoiningTheMatchQueueIs409AndLeavesNoQueueRow() {
        Account me = newVerifiedAccount();
        String id = startOk(me);

        Api.Resp join = api.post("/api/match/join", null, me.accessToken());

        assertThat(join.status()).isEqualTo(409);
        assertThat(join.code()).isEqualTo("AI_SESSION_ACTIVE");
        assertThat(jdbc.queryForObject("select count(*) from match_queue", Integer.class)).isZero();
        end(me, id);
        assertThat(api.post("/api/match/join", null, me.accessToken()).status()).as("kết thúc buổi AI thì tìm bạn luyện được").isEqualTo(200);
    }

    @Test
    void whileInAiSessionCallingAFriendIs409AndBeingCalledIsBusy() {
        Account me = newVerifiedAccount();
        Account friend = newVerifiedAccount();
        long conv = makeFriends(me, friend);
        startOk(me);

        Api.Resp outgoing = api.post("/api/conversations/" + conv + "/call", null, me.accessToken());
        assertThat(outgoing.status()).isEqualTo(409);
        assertThat(outgoing.code()).isEqualTo("ALREADY_IN_CALL");

        Api.Resp incoming = api.post("/api/conversations/" + conv + "/call", null, friend.accessToken());
        assertThat(incoming.status()).isEqualTo(201);
        assertThat(incoming.<String>at("$.status")).as("người nhận đang luyện AI nên cuộc gọi được ghi là bận").isEqualTo("BUSY");
    }

    // ------------------------------------------------------------------ hạn mức theo ngày

    @Test
    void dailyQuotaStopsTheFourthSessionWith429() {
        Account me = newVerifiedAccount();
        for (int i = 0; i < 3; i++) {
            String id = startOk(me);
            assertThat(end(me, id).status()).isEqualTo(200);
        }

        Api.Resp r = start(me, scenarioAt("B1"));

        assertThat(r.status()).isEqualTo(429);
        assertThat(r.code()).isEqualTo("AI_QUOTA_EXCEEDED");
        assertThat(jdbc.queryForObject("select count(*) from ai_session where user_id = ?", Integer.class, userId(me.email()))).isEqualTo(3);
    }

    @Test
    void quotaIsPerUserAndExpiresAtVietnamMidnight() {
        Account a = newVerifiedAccount();
        Account b = newVerifiedAccount();
        for (int i = 0; i < 3; i++) {
            end(a, startOk(a));
        }
        assertThat(start(a, scenarioAt("B1")).status()).isEqualTo(429);

        assertThat(start(b, scenarioAt("B1")).status()).as("hạn mức của người khác không bị ảnh hưởng").isEqualTo(201);

        var keys = redis.keys("ai:quota:" + userId(a.email()) + ":*");
        assertThat(keys).hasSize(1);
        Long ttl = redis.getExpire(keys.iterator().next());
        assertThat(ttl).as("khóa phải có hạn (hết lúc 00:00 giờ Việt Nam), không sống mãi").isBetween(1L, 86_400L);
    }

    @Test
    void quotaIsRefundedWhenTheSurroundingTransactionRollsBack() {
        Account me = newVerifiedAccount();
        long uid = userId(me.email());
        var tx = new org.springframework.transaction.support.TransactionTemplate(transactionManager);

        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () -> tx.executeWithoutResult(s -> {
            assertThat(quota.tryConsume(uid)).isTrue();
            assertThat(quota.remaining(uid)).as("trong giao dịch đã bị trừ").isEqualTo(2);
            throw new IllegalStateException("giao dịch lùi lại sau khi đã trừ hạn mức");
        }));
        assertThat(quota.remaining(uid)).as("giao dịch lùi thì phải trả lại lượt").isEqualTo(3);

        tx.executeWithoutResult(s -> assertThat(quota.tryConsume(uid)).isTrue());
        assertThat(quota.remaining(uid)).as("giao dịch commit thì lượt bị trừ thật").isEqualTo(2);
    }

    @Test
    void quotaNeverGoesNegativeOrCountsTheRejectedAttempt() {
        Account me = newVerifiedAccount();
        long uid = userId(me.email());
        for (int i = 0; i < 3; i++) {
            assertThat(quota.tryConsume(uid)).isTrue();
        }
        assertThat(quota.tryConsume(uid)).isFalse();
        assertThat(quota.tryConsume(uid)).isFalse();
        assertThat(quota.remaining(uid)).isZero();
        assertThat(redis.opsForValue().get("ai:quota:" + uid + ":" + java.time.format.DateTimeFormatter.BASIC_ISO_DATE.format(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")))))
                .as("lần bị từ chối không làm bộ đếm phình lên").isEqualTo("3");
    }

    // ------------------------------------------------------------------ kết thúc

    @Test
    void endClosesTheSessionAndTotalsTheTurns() {
        Account me = newVerifiedAccount();
        String id = startOk(me);
        addTurn(id, 0, 10.4, "Hello", "Hi there");
        addTurn(id, 1, 20.4, "I go to school yesterday", "Oh, you went to school?");

        Api.Resp r = end(me, id);

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.status")).isEqualTo("ENDED");
        assertThat(r.<Integer>at("$.turnCount")).isEqualTo(2);
        assertThat(r.<Integer>at("$.speakingSeconds")).as("làm tròn tổng 30,8 giây").isEqualTo(31);
        assertThat(r.<String>at("$.endedAt")).isNotBlank();
    }

    @Test
    void endTwiceReturnsTheSameSessionWithoutChangingIt() {
        Account me = newVerifiedAccount();
        String id = startOk(me);
        Api.Resp first = end(me, id);
        addTurn(id, 0, 99, "late", "late");   // lượt đến muộn sau khi đã kết thúc không đổi số đã chốt

        Api.Resp second = end(me, id);

        assertThat(second.status()).isEqualTo(200);
        assertThat(second.<String>at("$.endedAt")).isEqualTo(first.<String>at("$.endedAt"));
        assertThat(second.<Integer>at("$.turnCount")).isZero();
    }

    @Test
    void endOfSomeoneElsesUnknownOrDeletedSessionIs404() {
        Account me = newVerifiedAccount();
        Account other = newVerifiedAccount();
        String id = startOk(me);

        assertThat(end(other, id).status()).isEqualTo(404);
        assertThat(end(me, UUID.randomUUID().toString()).code()).isEqualTo("SESSION_NOT_FOUND");
        assertThat(statusOf(id)).as("người khác không đóng được buổi của mình").isEqualTo("ACTIVE");
        assertThat(api.post("/api/ai/sessions/khong-phai-uuid/end", null, me.accessToken()).status()).isEqualTo(400);
    }

    @Test
    void endOfAnAbandonedSessionIs409() {
        Account me = newVerifiedAccount();
        String id = startOk(me);
        jdbc.update("update ai_session set started_at = now() - interval '2 hours' where id = ?::uuid", id);
        assertThat(sessions.abandonIdle()).isEqualTo(1);

        Api.Resp r = end(me, id);

        assertThat(r.status()).isEqualTo(409);
        assertThat(r.code()).isEqualTo("SESSION_ABANDONED");
    }

    // ------------------------------------------------------------------ lịch sử, xem lại

    @Test
    void historyIsNewestFirstPagedAndOnlyMine() {
        Account me = newVerifiedAccount();
        Account other = newVerifiedAccount();
        String oldest = endedSession(me, 300);
        String middle = endedSession(me, 200);
        String newest = endedSession(me, 100);
        endedSession(other, 50);

        Api.Resp page1 = list(me, "?limit=2");
        assertThat(page1.status()).isEqualTo(200);
        assertThat(page1.<List<String>>at("$.items[*].id")).containsExactly(newest, middle);
        assertThat(page1.<Boolean>at("$.hasMore")).isTrue();
        assertThat(page1.<String>at("$.items[0].scenarioTitle")).isNotBlank();

        String cursor = page1.at("$.items[1].startedAt");
        Api.Resp page2 = list(me, "?limit=2&before=" + cursor);
        assertThat(page2.<List<String>>at("$.items[*].id")).containsExactly(oldest);
        assertThat(page2.<Boolean>at("$.hasMore")).isFalse();
    }

    @Test
    void historyValidatesLimitAndBefore() {
        Account me = newVerifiedAccount();
        assertThat(list(me, "?limit=0").code()).isEqualTo("VALIDATION_ERROR");
        assertThat(list(me, "?limit=51").code()).isEqualTo("VALIDATION_ERROR");
        assertThat(list(me, "?before=hom-qua").status()).isEqualTo(400);
        assertThat(list(me, "").<List<Object>>at("$.items")).isEmpty();
    }

    @Test
    void historyShowsTheActiveSessionFirst() {
        Account me = newVerifiedAccount();
        endedSession(me, 100);
        String active = startOk(me);

        Api.Resp r = list(me, "");

        assertThat(r.<String>at("$.items[0].id")).isEqualTo(active);
        assertThat(r.<String>at("$.items[0].status")).isEqualTo("ACTIVE");
    }

    @Test
    void detailShowsTurnsInOrderWithCorrectionCards() {
        Account me = newVerifiedAccount();
        String id = startOk(me);
        addTurn(id, 1, 5, "second", "reply two");
        addTurn(id, 0, 5, "first", "reply one");

        Api.Resp r = api.get("/api/ai/sessions/" + id, me.accessToken());

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.<String>at("$.session.id")).isEqualTo(id);
        assertThat(r.<List<Integer>>at("$.turns[*].turnIndex")).containsExactly(0, 1);
        assertThat(r.<List<String>>at("$.turns[*].learnerText")).containsExactly("first", "second");
        assertThat(r.<Boolean>at("$.turns[0].correction.has_error")).isTrue();
        assertThat(r.<String>at("$.turns[0].correction.corrected")).isEqualTo("I went");
    }

    @Test
    void detailOfSomeoneElsesUnknownOrDeletedSessionIs404() {
        Account me = newVerifiedAccount();
        Account other = newVerifiedAccount();
        String id = endedSession(me, 10);

        assertThat(api.get("/api/ai/sessions/" + id, other.accessToken()).status()).isEqualTo(404);
        assertThat(api.get("/api/ai/sessions/" + UUID.randomUUID(), me.accessToken()).code()).isEqualTo("SESSION_NOT_FOUND");
        api.delete("/api/ai/sessions/" + id, me.accessToken());
        assertThat(api.get("/api/ai/sessions/" + id, me.accessToken()).status()).isEqualTo(404);
    }

    // ------------------------------------------------------------------ xóa

    @Test
    void deleteHidesTheSessionAndWipesTheConversationButKeepsTheRow() {
        Account me = newVerifiedAccount();
        String id = startOk(me);
        addTurn(id, 0, 12, "private words", "private reply");
        end(me, id);

        Api.Resp r = api.delete("/api/ai/sessions/" + id, me.accessToken());

        assertThat(r.status()).isEqualTo(204);
        assertThat(list(me, "").<List<Object>>at("$.items")).isEmpty();
        var turn = jdbc.queryForMap("select learner_text, ai_reply, correction, speaking_seconds from ai_turn where session_id = ?::uuid", id);
        assertThat(turn.get("learner_text")).isNull();
        assertThat(turn.get("ai_reply")).isNull();
        assertThat(turn.get("correction")).isNull();
        assertThat(turn.get("speaking_seconds")).as("số liệu giữ lại cho thống kê").isNotNull();
        assertThat(jdbc.queryForObject("select deleted_at is not null from ai_session where id = ?::uuid", Boolean.class, id)).isTrue();
    }

    @Test
    void deleteIsIdempotentAndOwnerOnly() {
        Account me = newVerifiedAccount();
        Account other = newVerifiedAccount();
        String id = endedSession(me, 10);

        assertThat(api.delete("/api/ai/sessions/" + id, other.accessToken()).status()).isEqualTo(404);
        assertThat(jdbc.queryForObject("select deleted_at is null from ai_session where id = ?::uuid", Boolean.class, id)).as("người khác không xóa được").isTrue();
        assertThat(api.delete("/api/ai/sessions/" + id, me.accessToken()).status()).isEqualTo(204);
        assertThat(api.delete("/api/ai/sessions/" + id, me.accessToken()).status()).as("xóa lại vẫn 204").isEqualTo(204);
        assertThat(api.delete("/api/ai/sessions/" + UUID.randomUUID(), me.accessToken()).status()).isEqualTo(404);
    }

    @Test
    void activeSessionCannotBeDeleted() {
        Account me = newVerifiedAccount();
        String id = startOk(me);

        Api.Resp r = api.delete("/api/ai/sessions/" + id, me.accessToken());

        assertThat(r.status()).isEqualTo(409);
        assertThat(r.code()).isEqualTo("SESSION_ACTIVE");
        assertThat(statusOf(id)).isEqualTo("ACTIVE");
    }

    @Test
    void deletedSessionStillCountsAndDoesNotBlockANewOne() {
        Account me = newVerifiedAccount();
        String id = startOk(me);
        end(me, id);
        api.delete("/api/ai/sessions/" + id, me.accessToken());

        Api.Resp next = start(me, scenarioAt("B1"));

        assertThat(next.status()).isEqualTo(201);
        assertThat(next.<Integer>at("$.remainingToday")).as("xóa buổi không hoàn lại hạn mức (tránh luyện rồi xóa để vượt hạn)").isEqualTo(1);
    }

    // ------------------------------------------------------------------ bỏ quên, khóa tài khoản

    @Test
    void sweeperAbandonsOnlyIdleActiveSessionsAndFreesTheUser() {
        Account idle = newVerifiedAccount();
        Account recent = newVerifiedAccount();
        Account talking = newVerifiedAccount();
        String idleId = startOk(idle);
        String recentId = startOk(recent);
        String talkingId = startOk(talking);
        jdbc.update("update ai_session set started_at = now() - interval '2 hours' where id in (?::uuid, ?::uuid)", idleId, talkingId);
        addTurn(talkingId, 0, 8, "still here", "great");   // buổi bắt đầu từ lâu nhưng vừa có lượt nói: không bị bỏ quên
        addTurn(idleId, 0, 4, "hi", "hello");
        jdbc.update("update ai_turn set created_at = now() - interval '1 hour' where session_id = ?::uuid", idleId);

        int closed = sessions.abandonIdle();

        assertThat(closed).isEqualTo(1);
        assertThat(statusOf(idleId)).isEqualTo("ABANDONED");
        assertThat(statusOf(recentId)).isEqualTo("ACTIVE");
        assertThat(statusOf(talkingId)).isEqualTo("ACTIVE");
        var row = jdbc.queryForMap("select turn_count, speaking_seconds, ended_at is not null as closed from ai_session where id = ?::uuid", idleId);
        assertThat(row.get("turn_count")).isEqualTo(1);
        assertThat(row.get("speaking_seconds")).isEqualTo(4);
        assertThat(row.get("closed")).isEqualTo(true);
        assertThat(start(idle, scenarioAt("B1")).status()).as("buổi bị bỏ quên không chặn buổi mới").isEqualTo(201);
        assertThat(api.post("/api/match/join", null, recent.accessToken()).status()).as("buổi còn đang chạy vẫn chặn ghép cặp").isEqualTo(409);
    }

    @Test
    void banningAUserClosesTheirActiveSession() {
        Account admin = newAdmin();
        Account me = newVerifiedAccount();
        String id = startOk(me);

        Api.Resp ban = api.post("/api/admin/users/" + userId(me.email()) + "/ban", Json.of("reason", "thử"), admin.accessToken());

        assertThat(ban.status()).as(ban.body()).isEqualTo(200);
        assertThat(statusOf(id)).isEqualTo("ABANDONED");
        assertThat(jdbc.queryForObject("select ended_at is not null from ai_session where id = ?::uuid", Boolean.class, id)).isTrue();
    }

    @Test
    void databaseItselfForbidsTwoActiveSessionsOfOneUser() {
        Account me = newVerifiedAccount();
        startOk(me);
        long uid = userId(me.email());

        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.dao.DuplicateKeyException.class, () ->
                jdbc.update("insert into ai_session (id, user_id, scenario_id, scenario_level, user_level_at_start, counts_for_level, mode, correction_mode)"
                        + " values (gen_random_uuid(), ?, ?, 'B1', 'B1', true, 'TURN', 'END')", uid, scenarioAt("B1")));
    }
}

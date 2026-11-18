package com.pairup.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import com.pairup.ai.llm.ChatMessage;
import com.pairup.ai.service.AiQuota;
import com.pairup.support.AiSocket;
import com.pairup.support.Api;
import com.pairup.support.Json;
import com.pairup.support.MessagingTestBase;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Tiếp tục một buổi cũ ({@code POST /api/ai/sessions/{id}/resume}) trên PostgreSQL, Redis và RabbitMQ thật với LLM giả: tạo buổi MỚI nối tiếp (resumed_from_id), gia sư nhớ ngữ cảnh (các lượt cuối
 * của buổi cũ vào lịch sử), buổi cũ không đổi, buổi mới được chấm riêng, các lỗi và quy tắc (một buổi chỉ được nối một lần, hạn mức, buổi đang chạy...).
 */
class AiResumeTest extends MessagingTestBase {

    private static final Duration WAIT = Duration.ofSeconds(20);

    @Autowired AiQuota quota;

    private Account learner() {
        Account me = newVerifiedAccount();
        jdbc.update("update users set level = 'B1' where email = ?", me.email());
        return me;
    }

    private String scenario() {
        return jdbc.queryForObject("select id from scenario where level = 'B1' and active order by id limit 1", String.class);
    }

    /** Một buổi đã đóng (tạo bằng SQL, không xếp việc nào) với {@code turns} lượt: lượt i nói "OLD i ..." và gia sư đáp "Old reply i."; lượt cuối có lời đáp nếu {@code lastReplied}. */
    private UUID closedSession(Account me, String status, String correctionMode, int turns, boolean lastReplied) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into ai_session (id, user_id, scenario_id, scenario_level, user_level_at_start, counts_for_level, mode, correction_mode, status, ended_at, turn_count)"
                + " values (?, ?, ?, 'B1', 'B1', true, 'TURN', ?, ?, now(), ?)", id, userId(me.email()), scenario(), correctionMode, status, turns);
        for (int i = 0; i < turns; i++) {
            boolean replied = i < turns - 1 || lastReplied;
            jdbc.update("insert into ai_turn (session_id, turn_index, learner_text, ai_reply, reply_status, correction_status) values (?, ?, ?, ?, ?, 'DONE')",
                    id, i, "OLD " + i + " I went to the shop", replied ? "Old reply " + i + "." : null, replied ? "DONE" : "FAILED");
        }
        return id;
    }

    private Api.Resp resume(Account me, UUID id) {
        return api.post("/api/ai/sessions/" + id + "/resume", null, me.accessToken());
    }

    private AiSocket connect(Account me) throws Exception {
        return new AiSocket(wsConnect(me.accessToken()));
    }

    // ------------------------------------------------------------------ tạo buổi mới

    @Test
    @DisplayName("Tiếp tục: tạo buổi MỚI (ACTIVE) nối tiếp buổi cũ cùng chủ đề, giữ cách sửa lỗi, câu mở đầu là lời chào cộng câu cuối gia sư đã nói; trừ hạn mức; buổi cũ không đổi")
    void resumeCreatesANewSessionLinkedToTheOldOne() {
        Account me = learner();
        UUID old = closedSession(me, "ENDED", "IMMEDIATE", 3, true);

        Api.Resp r = resume(me, old);

        assertThat(r.status()).as(r.body()).isEqualTo(201);
        UUID created = UUID.fromString(r.at("$.session.id"));
        assertThat(created).isNotEqualTo(old);
        assertThat(r.<String>at("$.session.resumedFromId")).isEqualTo(old.toString());
        assertThat(r.<String>at("$.session.status")).isEqualTo("ACTIVE");
        assertThat(r.<String>at("$.session.scenarioId")).isEqualTo(scenario());
        assertThat(r.<String>at("$.session.correctionMode")).as("giữ cách sửa lỗi của buổi cũ").isEqualTo("IMMEDIATE");
        assertThat(r.<String>at("$.session.mode")).isEqualTo("TURN");
        assertThat(r.<Integer>at("$.session.turnCount")).isZero();
        assertThat(r.<String>at("$.openingLine")).isEqualTo("Welcome back! Let's pick up where we left off. Old reply 2.");
        assertThat(r.<List<String>>at("$.suggestedPhrases")).isNotEmpty();
        assertThat(r.<Integer>at("$.remainingToday")).as("trừ hạn mức như buổi mới (mặc định thử 3 buổi/ngày)").isEqualTo(2);
        assertThat(jdbc.queryForObject("select opening_line from ai_session where id = ?", String.class, created)).isEqualTo(r.<String>at("$.openingLine"));
        assertThat(jdbc.queryForObject("select resumed_from_id from ai_session where id = ?", UUID.class, created)).isEqualTo(old);
        assertThat(jdbc.queryForMap("select status, turn_count from ai_session where id = ?", old)).containsEntry("status", "ENDED").containsEntry("turn_count", 3);
        assertThat(jdbc.queryForObject("select count(*) from ai_turn where session_id = ?", Integer.class, old)).as("buổi cũ giữ nguyên các lượt").isEqualTo(3);
        assertThat(jdbc.queryForObject("select count(*) from ai_turn where session_id = ?", Integer.class, created)).isZero();
    }

    @Test
    @DisplayName("Lượt cuối của buổi cũ không có lời đáp (hỏng/hủy): câu mở đầu chỉ là lời chào; buổi bị bỏ quên (ABANDONED) cũng tiếp tục được")
    void anAbandonedSessionWithoutALastReplyResumesWithJustTheGreeting() {
        Account me = learner();
        UUID old = closedSession(me, "ABANDONED", "END", 2, false);

        Api.Resp r = resume(me, old);

        assertThat(r.status()).as(r.body()).isEqualTo(201);
        assertThat(r.<String>at("$.openingLine")).isEqualTo("Welcome back! Let's pick up where we left off.");
        assertThat(r.<String>at("$.session.correctionMode")).isEqualTo("END");
    }

    @Test
    @DisplayName("Body tùy chọn: correctionMode đổi được cho buổi tiếp tục; sai giá trị thì 400 và không trừ hạn mức")
    void theCorrectionModeCanBeOverriddenAndMustBeValid() {
        Account me = learner();
        UUID old = closedSession(me, "ENDED", "END", 2, true);

        Api.Resp bad = api.post("/api/ai/sessions/" + old + "/resume", Json.of("correctionMode", "SOMETIMES"), me.accessToken());
        assertThat(bad.status()).isEqualTo(400);
        assertThat(bad.code()).isEqualTo("VALIDATION_ERROR");

        Api.Resp ok = api.post("/api/ai/sessions/" + old + "/resume", Json.of("correctionMode", "immediate"), me.accessToken());
        assertThat(ok.status()).as(ok.body()).isEqualTo(201);
        assertThat(ok.<String>at("$.session.correctionMode")).isEqualTo("IMMEDIATE");
        assertThat(ok.<Integer>at("$.remainingToday")).as("lần 400 không bị trừ").isEqualTo(2);
    }

    // ------------------------------------------------------------------ gia sư nhớ ngữ cảnh

    @Test
    @DisplayName("Gia sư nhớ ngữ cảnh: lượt nói đầu của buổi mới gửi mô hình kèm các lượt cuối của buổi cũ (cũ trước, mới sau, tối đa 10 lượt), không có câu mở đầu của kịch bản; lượt sau nối thêm lượt mới")
    void theTutorGetsTheLastTurnsOfTheOldSession() throws Exception {
        Account me = learner();
        UUID old = closedSession(me, "ENDED", "END", 12, true);
        Api.Resp r = resume(me, old);
        assertThat(r.status()).as(r.body()).isEqualTo(201);
        UUID session = UUID.fromString(r.at("$.session.id"));
        AiSocket ws = connect(me);

        ws.say(session, "Then I went home");
        assertThat(ws.awaitEvent("REPLY_END", WAIT)).isNotNull();

        var first = llm.chatRequests().get(0);
        assertThat(first.context().openingLine()).as("buổi tiếp tục không dùng câu mở đầu của kịch bản").isNull();
        List<ChatMessage> history = first.history();
        assertThat(history).hasSize(20);
        assertThat(history.get(0).text()).isEqualTo("OLD 2 I went to the shop");
        assertThat(history.get(0).learner()).isTrue();
        assertThat(history.get(1).text()).isEqualTo("Old reply 2.");
        assertThat(history.get(19).text()).isEqualTo("Old reply 11.");
        assertThat(first.learnerText()).isEqualTo("Then I went home");

        ws.say(session, "And then I slept");
        assertThat(ws.awaitEvent("REPLY_END", WAIT)).isNotNull();

        List<ChatMessage> second = llm.chatRequests().get(1).history();
        assertThat(second).as("9 lượt cuối buổi cũ + 1 lượt mới = 10 lượt").hasSize(20);
        assertThat(second.get(0).text()).isEqualTo("OLD 3 I went to the shop");
        assertThat(second.get(second.size() - 2).text()).isEqualTo("Then I went home");
        assertThat(second.get(second.size() - 1).text()).isEqualTo("Reply to: Then I went home");
    }

    @Test
    @DisplayName("Buổi cũ ngắn hơn giới hạn: toàn bộ lượt cũ vào lịch sử; buổi cũ đã xóa nội dung thì không lọt gì vào lịch sử")
    void aShortOldSessionIsFullyIncludedAndDeletedTextNeverLeaks() throws Exception {
        Account me = learner();
        UUID old = closedSession(me, "ENDED", "END", 2, true);
        UUID session = UUID.fromString(resume(me, old).<String>at("$.session.id"));
        AiSocket ws = connect(me);
        ws.say(session, "Then I went home");
        assertThat(ws.awaitEvent("REPLY_END", WAIT)).isNotNull();
        assertThat(llm.chatRequests().get(0).history()).extracting(ChatMessage::text)
                .containsExactly("OLD 0 I went to the shop", "Old reply 0.", "OLD 1 I went to the shop", "Old reply 1.");

        // người dùng xóa buổi cũ (xóa mềm, xóa nội dung) giữa chừng: lượt sau không còn thấy nội dung cũ
        jdbc.update("update ai_session set deleted_at = now() where id = ?", old);
        jdbc.update("update ai_turn set learner_text = null, ai_reply = null where session_id = ?", old);
        ws.say(session, "Another sentence here");
        assertThat(ws.awaitEvent("REPLY_END", WAIT)).isNotNull();
        assertThat(llm.chatRequests().get(1).history()).extracting(ChatMessage::text).containsExactly("Then I went home", "Reply to: Then I went home");
    }

    @Test
    @DisplayName("Câu liền trước của gia sư (cho thẻ sửa lỗi) và gợi ý ở lượt đầu của buổi tiếp tục là CÂU MỞ ĐẦU RIÊNG của buổi (lời chào + câu cuối cũ), không phải câu mở đầu của kịch bản")
    void thePreviousTutorLineOfTheFirstTurnIsTheResumeOpening() throws Exception {
        Account me = learner();
        UUID old = closedSession(me, "ENDED", "END", 3, true);
        Api.Resp r = resume(me, old);
        UUID session = UUID.fromString(r.at("$.session.id"));
        String opening = r.at("$.openingLine");
        AiSocket ws = connect(me);

        ws.hint(session);
        assertThat(ws.awaitEvent("HINT", WAIT)).isNotNull();
        assertThat(llm.suggestRequests().get(0).previousAiLine()).isEqualTo(opening);

        ws.say(session, "I goes to school every day");
        assertThat(ws.awaitEvent("REPLY_END", WAIT)).isNotNull();
        await().atMost(WAIT).until(() -> llm.correctCalls() == 1);
        assertThat(llm.correctRequests().get(0).previousAiLine()).isEqualTo(opening);
    }

    @Test
    @DisplayName("Buổi tiếp tục được chấm RIÊNG: bản ghi gửi AI nhận xét mở đầu bằng câu mở đầu của buổi tiếp tục và chỉ có các lượt MỚI (không lẫn lượt buổi cũ); buổi cũ không bị chấm lại")
    void theResumedSessionIsScoredOnItsOwnTurnsOnly() {
        Account me = learner();
        UUID old = closedSession(me, "ENDED", "END", 3, true);
        Api.Resp r = resume(me, old);
        String session = r.at("$.session.id");
        String opening = r.at("$.openingLine");
        for (int i = 0; i < 4; i++) {
            String text = java.util.stream.IntStream.range(i * 25, i * 25 + 25).mapToObj(n -> "w" + n).collect(java.util.stream.Collectors.joining(" "));
            jdbc.update("insert into ai_turn (session_id, turn_index, learner_text, stt_confidence, speaking_seconds, ai_reply, reply_status, correction_status)"
                    + " values (?::uuid, ?, ?, 0.9, 15, 'ok', 'DONE', 'DONE')", session, i, text);
        }

        assertThat(api.post("/api/ai/sessions/" + session + "/end", null, me.accessToken()).status()).isEqualTo(200);

        await().atMost(WAIT).until(() -> jdbc.queryForObject("select count(*) from ai_feedback where session_id = ?::uuid", Integer.class, session) == 1);
        assertThat(llm.assessCalls()).isEqualTo(1);
        var transcript = llm.assessRequests().get(0).transcript();
        assertThat(transcript.get(0).learner()).isFalse();
        assertThat(transcript.get(0).text()).isEqualTo(opening);
        assertThat(transcript).extracting(l -> l.text()).noneMatch(t -> t.startsWith("OLD "));
        assertThat(jdbc.queryForObject("select count(*) from ai_feedback where session_id = ?", Integer.class, old)).as("buổi cũ không bị chấm lại").isZero();
        assertThat(jdbc.queryForObject("select word_count from ai_feedback where session_id = ?::uuid", Integer.class, session)).isEqualTo(100);
    }

    // ------------------------------------------------------------------ lỗi và quy tắc

    @Test
    void unknownForeignDeletedAndUnauthenticatedAreRejected() {
        Account me = learner();
        Account other = learner();
        UUID foreign = closedSession(other, "ENDED", "END", 2, true);
        UUID deleted = closedSession(me, "ENDED", "END", 2, true);
        jdbc.update("update ai_session set deleted_at = now() where id = ?", deleted);

        for (UUID id : List.of(UUID.randomUUID(), foreign, deleted)) {
            Api.Resp r = resume(me, id);
            assertThat(r.status()).as(id.toString()).isEqualTo(404);
            assertThat(r.code()).isEqualTo("SESSION_NOT_FOUND");
        }
        assertThat(api.post("/api/ai/sessions/" + foreign + "/resume", null).status()).isEqualTo(401);
        assertThat(quota.remaining(userId(me.email()))).as("lỗi không trừ hạn mức").isEqualTo(3);
    }

    @Test
    @DisplayName("Buổi cũ chưa có lượt nói nào (hoặc nội dung đã bị xóa): 409 NOTHING_TO_RESUME")
    void aSessionWithNothingSaidCannotBeResumed() {
        Account me = learner();
        UUID empty = closedSession(me, "ENDED", "END", 0, true);
        UUID wiped = closedSession(me, "ENDED", "END", 2, true);
        jdbc.update("update ai_turn set learner_text = null, ai_reply = null where session_id = ?", wiped);

        for (UUID id : List.of(empty, wiped)) {
            Api.Resp r = resume(me, id);
            assertThat(r.status()).as(id.toString()).isEqualTo(409);
            assertThat(r.code()).isEqualTo("NOTHING_TO_RESUME");
        }
    }

    @Test
    @DisplayName("Mỗi buổi chỉ tiếp tục được MỘT lần (409 ALREADY_RESUMED): muốn nối tiếp thì tiếp tục buổi mới nhất (chuỗi); buổi nối đã xóa thì tiếp tục lại buổi cũ được")
    void aSessionCanBeResumedOnlyOnceAndChainsWork() {
        Account me = learner();
        UUID a = closedSession(me, "ENDED", "END", 2, true);
        UUID b = UUID.fromString(resume(me, a).<String>at("$.session.id"));
        jdbc.update("insert into ai_turn (session_id, turn_index, learner_text, ai_reply, reply_status, correction_status) values (?, 0, 'NEW zero in b', 'B reply.', 'DONE', 'DONE')", b);
        jdbc.update("update ai_session set status = 'ENDED', ended_at = now(), turn_count = 1 where id = ?", b);

        Api.Resp again = resume(me, a);
        assertThat(again.status()).isEqualTo(409);
        assertThat(again.code()).isEqualTo("ALREADY_RESUMED");

        Api.Resp chained = resume(me, b);
        assertThat(chained.status()).as(chained.body()).isEqualTo(201);
        assertThat(chained.<String>at("$.session.resumedFromId")).isEqualTo(b.toString());
        assertThat(chained.<String>at("$.openingLine")).endsWith("B reply.");
        UUID c = UUID.fromString(chained.at("$.session.id"));
        jdbc.update("update ai_session set status = 'ENDED', ended_at = now() where id = ?", c);
        jdbc.update("update ai_session set deleted_at = now() where id = ?", c);

        Api.Resp afterDelete = resume(me, b);
        assertThat(afterDelete.status()).as("buổi nối đã xóa thì tiếp tục lại được").isEqualTo(201);
    }

    @Test
    @DisplayName("Đang có buổi AI chạy: 409 AI_SESSION_ACTIVE và không trừ hạn mức")
    void aUserWithARunningSessionCannotResume() {
        Account me = learner();
        UUID old = closedSession(me, "ENDED", "END", 2, true);
        Api.Resp running = api.post("/api/ai/sessions", Json.of("scenario", scenario()), me.accessToken());
        assertThat(running.status()).isEqualTo(201);

        Api.Resp r = resume(me, old);

        assertThat(r.status()).isEqualTo(409);
        assertThat(r.code()).isEqualTo("AI_SESSION_ACTIVE");
        assertThat(quota.remaining(userId(me.email()))).as("chỉ buổi vừa bắt đầu bị trừ").isEqualTo(2);
    }

    @Test
    @DisplayName("Đang chờ ghép cặp: 409 USER_BUSY và không trừ hạn mức; rảnh rồi thì tiếp tục được")
    void waitingInTheMatchQueueMakesResumeFailWithUserBusy() {
        Account me = learner();
        UUID old = closedSession(me, "ENDED", "END", 2, true);
        assertThat(api.post("/api/match/join", null, me.accessToken()).status()).isEqualTo(200);

        Api.Resp r = resume(me, old);

        assertThat(r.status()).isEqualTo(409);
        assertThat(r.code()).isEqualTo("USER_BUSY");
        api.post("/api/match/leave", null, me.accessToken());
        Api.Resp ok = resume(me, old);
        assertThat(ok.status()).as(ok.body()).isEqualTo(201);
        assertThat(ok.<Integer>at("$.remainingToday")).as("lần USER_BUSY không bị trừ").isEqualTo(2);
    }

    @Test
    @DisplayName("Chủ đề của buổi cũ đã bị ẩn: 404 SCENARIO_NOT_FOUND (không trừ hạn mức)")
    void aHiddenScenarioCannotBeResumed() {
        Account me = learner();
        UUID old = closedSession(me, "ENDED", "END", 2, true);
        String scenario = scenario();
        jdbc.update("update scenario set active = false where id = ?", scenario);
        try {
            Api.Resp r = resume(me, old);
            assertThat(r.status()).isEqualTo(404);
            assertThat(r.code()).isEqualTo("SCENARIO_NOT_FOUND");
            assertThat(quota.remaining(userId(me.email()))).isEqualTo(3);
        } finally {
            jdbc.update("update scenario set active = true where id = ?", scenario);
        }
    }

    @Test
    @DisplayName("Hết hạn mức hôm nay: 429 AI_QUOTA_EXCEEDED (tiếp tục cũng tốn một buổi)")
    void resumingCostsAQuotaSession() {
        Account me = learner();
        UUID old = closedSession(me, "ENDED", "END", 2, true);
        long uid = userId(me.email());
        for (int i = 0; i < 3; i++) {
            assertThat(quota.tryConsume(uid)).isTrue();
        }

        Api.Resp r = resume(me, old);

        assertThat(r.status()).isEqualTo(429);
        assertThat(r.code()).isEqualTo("AI_QUOTA_EXCEEDED");
        assertThat(jdbc.queryForObject("select count(*) from ai_session where resumed_from_id = ?", Integer.class, old)).isZero();
    }

    @Test
    @DisplayName("Danh sách và chi tiết buổi trả resumedFromId (null với buổi thường)")
    void listAndDetailShowTheLink() {
        Account me = learner();
        UUID old = closedSession(me, "ENDED", "END", 2, true);
        UUID created = UUID.fromString(resume(me, old).<String>at("$.session.id"));

        Api.Resp list = api.get("/api/ai/sessions", me.accessToken());
        List<java.util.Map<String, Object>> items = JsonPath.read(list.body(), "$.items");
        assertThat(items).hasSize(2);
        for (var item : items) {
            if (item.get("id").equals(created.toString())) {
                assertThat(item.get("resumedFromId")).isEqualTo(old.toString());
            } else {
                assertThat(item.get("resumedFromId")).as("buổi thường không có resumedFromId").isNull();
            }
        }
        assertThat(api.get("/api/ai/sessions/" + created, me.accessToken()).<String>at("$.session.resumedFromId")).isEqualTo(old.toString());
    }
}

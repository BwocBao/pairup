package com.pairup.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import com.pairup.support.Api;
import com.pairup.support.AiSocket;
import com.pairup.support.Json;
import com.pairup.support.MessagingTestBase;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Hội thoại với gia sư AI qua WebSocket thật: người học gửi lượt nói ở /app/ai/say, nhận ACK, rồi lời đáp từng câu ở /user/queue/ai
 * (REPLY_SENTENCE, REPLY_END) hoặc ERROR; lỗi dữ liệu báo ở /user/queue/errors. PostgreSQL, Redis và RabbitMQ thật, LLM giả điều khiển được.
 */
class AiConversationTest extends MessagingTestBase {

    private static final Duration WAIT = Duration.ofSeconds(15);
    private static final Duration QUIET = Duration.ofMillis(600);

    // ------------------------------------------------------------------ hàm hỗ trợ

    private Account learner() {
        Account me = newVerifiedAccount();
        jdbc.update("update users set level = 'B1' where email = ?", me.email());
        return me;
    }

    private UUID startSession(Account me) {
        String scenario = jdbc.queryForObject("select id from scenario where level = 'B1' and active order by id limit 1", String.class);
        Api.Resp r = api.post("/api/ai/sessions", Json.of("scenario", scenario), me.accessToken());
        assertThat(r.status()).as(r.body()).isEqualTo(201);
        return UUID.fromString(r.at("$.session.id"));
    }

    private AiSocket connect(Account me) throws Exception {
        return new AiSocket(wsConnect(me.accessToken()));
    }

    private static String str(String json, String path) {
        return JsonPath.read(json, path);
    }

    private static int num(String json, String path) {
        return JsonPath.<Number>read(json, path).intValue();
    }

    private static String words(int from, int n) {
        return String.join(" ", java.util.stream.IntStream.range(from, from + n).mapToObj(i -> "w" + i).toList());
    }

    private int turnRows(UUID session) {
        return jdbc.queryForObject("select count(*) from ai_turn where session_id = ?", Integer.class, session);
    }

    // ------------------------------------------------------------------ đường đi chính

    @Test
    @DisplayName("Nói một lượt: nhận ACK (kèm turnIndex và clientTurnId), rồi từng câu REPLY_SENTENCE theo thứ tự, rồi REPLY_END kèm toàn văn; lượt được lưu đầy đủ")
    void sayGetsAckThenSentencesThenEnd() throws Exception {
        Account me = learner();
        UUID session = startSession(me);
        AiSocket ws = connect(me);
        llm.replyText("Nice to meet you. Where are you from? I live in Hanoi!");

        ws.say(session, "Hello, my name is Linh", 0.9, 4.5, "t-1");

        String ack = ws.awaitEvent("ACK", WAIT);
        assertThat(ack).as("ACK").isNotNull();
        assertThat(num(ack, "$.turnIndex")).isZero();
        assertThat(str(ack, "$.clientTurnId")).isEqualTo("t-1");
        assertThat(str(ack, "$.sessionId")).isEqualTo(session.toString());

        List<String> sentences = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            String s = ws.awaitEvent("REPLY_SENTENCE", WAIT);
            assertThat(s).as("câu %d", i).isNotNull();
            sentences.add(s);
        }
        assertThat(sentences).extracting(s -> num(s, "$.index")).as("đúng thứ tự").containsExactly(0, 1, 2);
        assertThat(sentences).extracting(s -> str(s, "$.text")).containsExactly("Nice to meet you.", "Where are you from?", "I live in Hanoi!");
        assertThat(sentences).extracting(s -> num(s, "$.turnIndex")).containsOnly(0);

        String end = ws.awaitEvent("REPLY_END", WAIT);
        assertThat(end).as("REPLY_END").isNotNull();
        assertThat(str(end, "$.text")).isEqualTo("Nice to meet you. Where are you from? I live in Hanoi!");
        assertThat(num(end, "$.sentenceCount")).isEqualTo(3);

        var turn = jdbc.queryForMap("select learner_text, ai_reply, reply_status, stt_confidence, speaking_seconds from ai_turn where session_id = ? and turn_index = 0", session);
        assertThat(turn.get("learner_text")).isEqualTo("Hello, my name is Linh");
        assertThat(turn.get("ai_reply")).isEqualTo("Nice to meet you. Where are you from? I live in Hanoi!");
        assertThat(turn.get("reply_status")).isEqualTo("DONE");
        assertThat(((Number) turn.get("stt_confidence")).doubleValue()).isEqualTo(0.9, org.assertj.core.api.Assertions.within(1e-6));
        assertThat(((Number) turn.get("speaking_seconds")).doubleValue()).isEqualTo(4.5, org.assertj.core.api.Assertions.within(1e-6));
        assertThat(ws.drainEvents(QUIET)).as("không còn sự kiện thừa").isEmpty();
    }

    @Test
    void theClientTurnIdIsOptional() throws Exception {
        Account me = learner();
        UUID session = startSession(me);
        AiSocket ws = connect(me);

        ws.say(session, "Hello");

        String ack = ws.awaitEvent("ACK", WAIT);
        assertThat(ack).isNotNull();
        assertThat(JsonPath.<java.util.Map<String, Object>>read(ack, "$")).doesNotContainKey("clientTurnId");
        assertThat(ws.awaitEvent("REPLY_END", WAIT)).isNotNull();
    }

    @Test
    void successiveTurnsGetIncreasingIndexesAndShowUpInTheHistory() throws Exception {
        Account me = learner();
        UUID session = startSession(me);
        AiSocket ws = connect(me);

        ws.say(session, "First sentence from me", null, null, "a");
        assertThat(num(ws.awaitEvent("ACK", WAIT), "$.turnIndex")).isZero();
        assertThat(ws.awaitEvent("REPLY_END", WAIT)).isNotNull();
        ws.say(session, "Second sentence from me", null, null, "b");
        String ack2 = ws.awaitEvent("ACK", WAIT);
        assertThat(num(ack2, "$.turnIndex")).isEqualTo(1);
        assertThat(str(ack2, "$.clientTurnId")).isEqualTo("b");
        assertThat(ws.awaitEvent("REPLY_END", WAIT)).isNotNull();

        Api.Resp detail = api.get("/api/ai/sessions/" + session, me.accessToken());
        assertThat(detail.<List<String>>at("$.turns[*].learnerText")).containsExactly("First sentence from me", "Second sentence from me");
        assertThat(detail.<List<String>>at("$.turns[*].aiReply")).containsExactly("Reply to: First sentence from me", "Reply to: Second sentence from me");
    }

    @Test
    @DisplayName("Lời người học được lưu NGAY khi nói, trước khi AI đáp: chưa đáp thì ai_reply còn null và reply_status là PENDING")
    void theLearnersWordsAreSavedBeforeTheAiAnswers() throws Exception {
        Account me = learner();
        UUID session = startSession(me);
        AiSocket ws = connect(me);
        llm.delay(2000);

        ws.say(session, "I am still waiting for the tutor");

        assertThat(ws.awaitEvent("ACK", WAIT)).isNotNull();
        var turn = jdbc.queryForMap("select learner_text, ai_reply, reply_status from ai_turn where session_id = ? and turn_index = 0", session);
        assertThat(turn.get("learner_text")).isEqualTo("I am still waiting for the tutor");
        assertThat(turn.get("ai_reply")).isNull();
        assertThat(turn.get("reply_status")).isEqualTo("PENDING");
        Api.Resp detail = api.get("/api/ai/sessions/" + session, me.accessToken());
        assertThat(detail.<String>at("$.turns[0].learnerText")).isEqualTo("I am still waiting for the tutor");
        assertThat(detail.<Object>at("$.turns[0].aiReply")).isNull();
        assertThat(ws.awaitEvent("REPLY_END", WAIT)).as("rồi vẫn đáp").isNotNull();
    }

    // ------------------------------------------------------------------ một lượt chờ AI mỗi buổi

    @Test
    @DisplayName("Nói tiếp khi AI chưa đáp lượt trước: TURN_PENDING kèm sessionId và clientTurnId; lượt đầu vẫn đáp bình thường, sau đó nói tiếp được")
    void aSecondTurnWhileTheFirstIsPendingIsRejected() throws Exception {
        Account me = learner();
        UUID session = startSession(me);
        AiSocket ws = connect(me);
        llm.delay(1500);

        ws.say(session, "First turn", null, null, "t-1");
        assertThat(ws.awaitEvent("ACK", WAIT)).isNotNull();
        ws.say(session, "Impatient second turn", null, null, "t-2");

        String error = ws.awaitError(WAIT);
        assertThat(error).isNotNull();
        assertThat(str(error, "$.code")).isEqualTo("TURN_PENDING");
        assertThat(str(error, "$.details.clientTurnId")).isEqualTo("t-2");
        assertThat(str(error, "$.details.sessionId")).isEqualTo(session.toString());
        assertThat(ws.awaitEvent("REPLY_END", WAIT)).as("lượt đầu vẫn được đáp").isNotNull();
        assertThat(turnRows(session)).as("lượt bị từ chối không được lưu").isEqualTo(1);

        llm.delay(0);
        ws.say(session, "Third turn", null, null, "t-3");
        String ack = ws.awaitEvent("ACK", WAIT);
        assertThat(num(ack, "$.turnIndex")).isEqualTo(1);
        assertThat(ws.awaitEvent("REPLY_END", WAIT)).isNotNull();
    }

    @Test
    @DisplayName("Hai máy của cùng một người nói CÙNG LÚC: chỉ một lượt được nhận, lượt kia bị TURN_PENDING; số thứ tự lượt không bao giờ trùng")
    void twoSimultaneousTurnsAreSerialised() throws Exception {
        Account me = learner();
        UUID session = startSession(me);
        AiSocket phone = connect(me);
        AiSocket tablet = connect(me);
        llm.delay(1500);                                // lượt được nhận phải còn PENDING khi lượt kia tới
        java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var a = pool.submit(() -> {
                go.await();
                phone.say(session, "From the phone", null, null, "p");
                return null;
            });
            var b = pool.submit(() -> {
                go.await();
                tablet.say(session, "From the tablet", null, null, "t");
                return null;
            });
            go.countDown();
            a.get();
            b.get();
        } finally {
            pool.shutdownNow();
        }

        // sự kiện và lỗi gửi tới MỌI máy của người đó (như chat), nên cả hai máy đều thấy cùng một ACK và cùng một lỗi
        await().atMost(WAIT).until(() -> turnRows(session) >= 1);
        String ack = phone.awaitEvent("ACK", WAIT);
        assertThat(ack).isNotNull();
        String errorPhone = phone.awaitError(WAIT);
        String errorTablet = tablet.awaitError(WAIT);
        assertThat(errorPhone).isNotNull();
        assertThat(errorTablet).isNotNull();
        assertThat(str(errorPhone, "$.code")).isEqualTo("TURN_PENDING");
        String rejected = str(errorPhone, "$.details.clientTurnId");
        assertThat(str(errorTablet, "$.details.clientTurnId")).as("cùng một lượt bị từ chối").isEqualTo(rejected);
        assertThat(str(ack, "$.clientTurnId")).as("lượt được nhận khác lượt bị từ chối").isNotEqualTo(rejected);
        assertThat(phone.awaitError(Duration.ofSeconds(1))).as("không có lỗi thứ hai").isNull();
        assertThat(turnRows(session)).as("chỉ một lượt được lưu").isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from outbox_event where routing_key = 'ai.chat'", Integer.class)).isEqualTo(1);
    }

    @Test
    void aPendingTurnThatIsTooOldIsMarkedFailedAndNoLongerBlocks() throws Exception {
        Account me = learner();
        UUID session = startSession(me);
        jdbc.update("insert into ai_turn (session_id, turn_index, learner_text, reply_status, created_at) values (?, 0, 'old turn', 'PENDING', now() - interval '5 minutes')", session);
        AiSocket ws = connect(me);

        ws.say(session, "A new turn");

        String ack = ws.awaitEvent("ACK", WAIT);
        assertThat(ack).isNotNull();
        assertThat(num(ack, "$.turnIndex")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select reply_status from ai_turn where session_id = ? and turn_index = 0", String.class, session)).isEqualTo("FAILED");
        assertThat(ws.awaitEvent("REPLY_END", WAIT)).isNotNull();
    }

    // ------------------------------------------------------------------ AI lỗi

    @Test
    @DisplayName("AI lỗi mãi: app nhận ACK rồi ERROR (AI_UNAVAILABLE); lượt FAILED nhưng lời người học còn; nói lại được")
    void whenTheAiKeepsFailingTheLearnerGetsAnErrorAndCanSpeakAgain() throws Exception {
        Account me = learner();
        UUID session = startSession(me);
        AiSocket ws = connect(me);
        llm.alwaysFail();

        ws.say(session, "Please answer me", 0.8, 3.0, "t-1");

        assertThat(ws.awaitEvent("ACK", WAIT)).isNotNull();
        String error = ws.awaitEvent("ERROR", WAIT);
        assertThat(error).as("sự kiện ERROR").isNotNull();
        assertThat(str(error, "$.code")).isEqualTo("AI_UNAVAILABLE");
        assertThat(num(error, "$.turnIndex")).isZero();
        assertThat(str(error, "$.sessionId")).isEqualTo(session.toString());
        var turn = jdbc.queryForMap("select learner_text, reply_status, ai_reply from ai_turn where session_id = ? and turn_index = 0", session);
        assertThat(turn.get("reply_status")).isEqualTo("FAILED");
        assertThat(turn.get("learner_text")).as("lời người học không mất").isEqualTo("Please answer me");

        llm.reset();                                   // AI hoạt động lại
        ws.say(session, "Are you there now?");
        String ack = ws.awaitEvent("ACK", WAIT);
        assertThat(num(ack, "$.turnIndex")).isEqualTo(1);
        assertThat(ws.awaitEvent("REPLY_END", WAIT)).isNotNull();
    }

    // ------------------------------------------------------------------ lỗi dữ liệu và quyền

    @Test
    void unknownSessionAndSomeoneElsesSessionAreNotFound() throws Exception {
        Account me = learner();
        Account other = learner();
        UUID othersSession = startSession(other);
        AiSocket ws = connect(me);

        ws.say(UUID.randomUUID(), "Hello", null, null, "x-1");
        String unknown = ws.awaitError(WAIT);
        ws.say(othersSession, "Let me in", null, null, "x-2");
        String foreign = ws.awaitError(WAIT);

        assertThat(str(unknown, "$.code")).isEqualTo("SESSION_NOT_FOUND");
        assertThat(str(unknown, "$.details.clientTurnId")).isEqualTo("x-1");
        assertThat(str(foreign, "$.code")).isEqualTo("SESSION_NOT_FOUND");
        assertThat(str(foreign, "$.details.clientTurnId")).isEqualTo("x-2");
        assertThat(turnRows(othersSession)).as("không được ghi vào buổi của người khác").isZero();
        assertThat(jdbc.queryForObject("select count(*) from outbox_event", Integer.class)).isZero();
    }

    @Test
    void anEndedSessionDoesNotTakeMoreTurns() throws Exception {
        Account me = learner();
        UUID session = startSession(me);
        assertThat(api.post("/api/ai/sessions/" + session + "/end", null, me.accessToken()).status()).isEqualTo(200);
        AiSocket ws = connect(me);

        ws.say(session, "One more thing", null, null, "late");

        String error = ws.awaitError(WAIT);
        assertThat(str(error, "$.code")).isEqualTo("SESSION_NOT_ACTIVE");
        assertThat(str(error, "$.details.clientTurnId")).isEqualTo("late");
        assertThat(turnRows(session)).isZero();
    }

    @Test
    @DisplayName("Dữ liệu sai: báo VALIDATION_ERROR ở kênh lỗi, không lưu lượt nào, không xếp việc, kết nối vẫn dùng được")
    void invalidRequestsAreRejectedAndTheConnectionSurvives() throws Exception {
        Account me = learner();
        UUID session = startSession(me);
        AiSocket ws = connect(me);
        String id = "\"sessionId\":\"" + session + "\"";
        List<String> bad = List.of(
                "{" + id + ",\"text\":\"\"}",                                                         // câu rỗng
                "{" + id + ",\"text\":\"   \"}",                                                      // chỉ khoảng trắng
                "{" + id + ",\"text\":\"" + "a".repeat(1001) + "\"}",                                 // quá dài
                "{" + id + "}",                                                                       // thiếu câu nói
                "{\"text\":\"hello\"}",                                                               // thiếu mã buổi
                "{" + id + ",\"text\":\"hi\",\"sttConfidence\":1.5}",                                 // độ tin cậy ngoài 0..1
                "{" + id + ",\"text\":\"hi\",\"sttConfidence\":-0.1}",
                "{" + id + ",\"text\":\"hi\",\"speakingSeconds\":601}",                               // nói quá lâu cho một lượt
                "{" + id + ",\"text\":\"hi\",\"speakingSeconds\":-1}",
                "{" + id + ",\"text\":\"hi\",\"clientTurnId\":\"" + "c".repeat(41) + "\"}");       // mã app quá dài
        for (String json : bad) {
            ws.sayRaw(json);
            String error = ws.awaitError(WAIT);
            assertThat(error).as(json).isNotNull();
            assertThat(str(error, "$.code")).as(json).isEqualTo("VALIDATION_ERROR");
        }

        assertThat(turnRows(session)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from outbox_event", Integer.class)).isZero();
        assertThat(llm.calls()).isZero();
        ws.say(session, "Now a valid one");
        assertThat(ws.awaitEvent("ACK", WAIT)).as("kết nối vẫn dùng được").isNotNull();
        assertThat(ws.awaitEvent("REPLY_END", WAIT)).isNotNull();
    }

    @Test
    void textIsTrimmedBeforeItIsSaved() throws Exception {
        Account me = learner();
        UUID session = startSession(me);
        AiSocket ws = connect(me);

        ws.say(session, "   padded sentence \n");

        assertThat(ws.awaitEvent("REPLY_END", WAIT)).isNotNull();
        assertThat(jdbc.queryForObject("select learner_text from ai_turn where session_id = ?", String.class, session)).isEqualTo("padded sentence");
    }

    @Test
    void thePeerNeverSeesSomeoneElsesConversation() throws Exception {
        Account me = learner();
        Account other = learner();
        UUID session = startSession(me);
        AiSocket mine = connect(me);
        AiSocket theirs = connect(other);

        mine.say(session, "This is private");

        assertThat(mine.awaitEvent("REPLY_END", WAIT)).isNotNull();
        assertThat(theirs.drainEvents(QUIET)).as("người khác không nhận gì").isEmpty();
        assertThat(theirs.pendingErrors()).isEmpty();
    }

    @Test
    void everyDeviceOfTheLearnerReceivesTheReply() throws Exception {
        Account me = learner();
        UUID session = startSession(me);
        AiSocket phone = connect(me);
        AiSocket tablet = connect(me);

        phone.say(session, "Hello from the phone");

        assertThat(phone.awaitEvent("REPLY_END", WAIT)).isNotNull();
        assertThat(tablet.awaitEvent("REPLY_END", WAIT)).as("máy thứ hai cũng nhận lời đáp").isNotNull();
    }

    // ------------------------------------------------------------------ từ đầu đến cuối

    @Test
    @DisplayName("Cả buổi qua WebSocket: nói 4 lượt kèm độ tin cậy và thời gian, kết thúc, nhận xét có điểm đúng công thức")
    void aWholeConversationEndsInAScoredFeedback() throws Exception {
        Account me = learner();
        UUID session = startSession(me);
        AiSocket ws = connect(me);
        llm.assessReplies("{\"vocab_appropriateness\":70,\"new_words\":[],\"strengths\":[],\"suggestion\":\"Tiếp tục phát huy\"}");

        for (int i = 0; i < 4; i++) {
            ws.say(session, words(i * 25, 25), 0.9, 15.0, "t-" + i);     // 25 từ khác nhau, 15 giây mỗi lượt
            assertThat(num(ws.awaitEvent("ACK", WAIT), "$.turnIndex")).isEqualTo(i);
            assertThat(ws.awaitEvent("REPLY_END", WAIT)).isNotNull();
        }
        assertThat(api.post("/api/ai/sessions/" + session + "/end", null, me.accessToken()).status()).isEqualTo(200);

        Api.Resp[] last = new Api.Resp[1];
        await().atMost(Duration.ofSeconds(20)).until(() -> {
            last[0] = api.get("/api/ai/sessions/" + session + "/feedback", me.accessToken());
            return !"PENDING".equals(last[0].at("$.status"));
        });
        Api.Resp r = last[0];
        // 100 từ trong 60 giây = 100 từ/phút (đúng khoảng 90-130 của B1); không có thẻ sửa lỗi nên ngữ pháp 100; từ vựng (100 + 70)/2 = 85; phát âm 90
        // tổng = 0,35 x 100 + 0,25 x 85 + 0,25 x 100 + 0,15 x 90 = 94,75 -> 95
        assertThat(r.<String>at("$.status")).isEqualTo("OK");
        assertThat(r.<Integer>at("$.scoreGrammar")).isEqualTo(100);
        assertThat(r.<Integer>at("$.scoreVocab")).isEqualTo(85);
        assertThat(r.<Integer>at("$.scoreFluency")).isEqualTo(100);
        assertThat(r.<Integer>at("$.scorePronunciation")).isEqualTo(90);
        assertThat(r.<Integer>at("$.scoreTotal")).isEqualTo(95);
        assertThat(r.<Number>at("$.wpm").doubleValue()).isEqualTo(100.0);
        assertThat(jdbc.queryForObject("select speaking_seconds from ai_session where id = ?", Integer.class, session)).as("phút luyện lấy từ thời gian nói app báo").isEqualTo(60);
    }
}

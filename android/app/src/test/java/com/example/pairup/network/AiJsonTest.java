package com.example.pairup.network;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.pairup.network.ApiModels.AiEvent;
import com.example.pairup.network.ApiModels.AiFeedback;
import com.example.pairup.network.ApiModels.AiMemory;
import com.example.pairup.network.ApiModels.AiSayRequest;
import com.example.pairup.network.ApiModels.AiScenario;
import com.example.pairup.network.ApiModels.AiSessionPage;
import com.example.pairup.network.ApiModels.AiSessionRef;
import com.example.pairup.network.ApiModels.ProgressResponse;
import com.example.pairup.network.ApiModels.StartAiSessionRequest;
import com.example.pairup.network.ApiModels.StartedAiSession;
import com.google.gson.Gson;
import com.google.gson.JsonObject;

import org.junit.Test;

/**
 * Hợp đồng JSON của gia sư AI với backend (các trường theo docs/swagger.json và docs/websocket.md §15): chủ đề, bắt đầu buổi, sự kiện WebSocket,
 * nhận xét cuối buổi, bộ nhớ, kỹ năng so với tuần trước, và các lệnh app gửi lên.
 */
public class AiJsonTest {

    private final Gson gson = new Gson();

    @Test
    public void scenarioIsParsed() {
        AiScenario s = gson.fromJson("{\"id\":\"ordering_food\",\"title\":\"Ordering food\",\"level\":\"A2\",\"goals\":[\"DAILY\",\"TRAVEL\"],"
                + "\"setting\":\"a friendly waiter\",\"learnerGoal\":\"Order food and drinks.\",\"estimatedMinutes\":\"5-10\",\"countsForLevel\":true}",
                AiScenario.class);
        assertEquals("ordering_food", s.id);
        assertEquals("A2", s.level);
        assertEquals(2, s.goals.size());
        assertEquals("5-10", s.estimatedMinutes);
        assertTrue(s.countsForLevel);
    }

    @Test
    public void startedSessionHasOpeningLineAndQuota() {
        StartedAiSession s = gson.fromJson("{\"session\":{\"id\":\"11111111-1111-1111-1111-111111111111\",\"scenarioId\":\"ordering_food\","
                + "\"scenarioTitle\":\"Ordering food\",\"scenarioLevel\":\"A2\",\"countsForLevel\":true,\"mode\":\"SCENARIO\",\"correctionMode\":\"IMMEDIATE\","
                + "\"status\":\"ACTIVE\",\"startedAt\":\"2026-11-18T08:00:00Z\",\"endedAt\":null,\"speakingSeconds\":0,\"turnCount\":0,\"resumedFromId\":null},"
                + "\"openingLine\":\"Good evening!\",\"suggestedPhrases\":[\"I'd like to order...\"],\"remainingToday\":4}", StartedAiSession.class);
        assertEquals("11111111-1111-1111-1111-111111111111", s.session.id);
        assertEquals("ACTIVE", s.session.status);
        assertEquals("IMMEDIATE", s.session.correctionMode);
        assertNull(s.session.resumedFromId);
        assertEquals("Good evening!", s.openingLine);
        assertEquals(4, s.remainingToday);
        assertEquals(1, s.suggestedPhrases.size());
    }

    @Test
    public void sessionPageKeepsResumeLinks() {
        AiSessionPage p = gson.fromJson("{\"items\":[{\"id\":\"b\",\"scenarioId\":\"x\",\"status\":\"ENDED\",\"turnCount\":3,\"resumedFromId\":\"a\"},"
                + "{\"id\":\"a\",\"scenarioId\":\"x\",\"status\":\"ENDED\",\"turnCount\":5,\"resumedFromId\":null}],\"hasMore\":true}", AiSessionPage.class);
        assertTrue(p.hasMore);
        assertEquals("a", p.items.get(0).resumedFromId);
        assertEquals(5, p.items.get(1).turnCount);
    }

    @Test
    public void eventsOfEachTypeAreParsed() {
        AiEvent ack = gson.fromJson("{\"type\":\"ACK\",\"sessionId\":\"s\",\"turnIndex\":0,\"clientTurnId\":\"c0\"}", AiEvent.class);
        assertEquals("ACK", ack.type);
        assertEquals(Integer.valueOf(0), ack.turnIndex);
        assertEquals("c0", ack.clientTurnId);

        AiEvent sentence = gson.fromJson("{\"type\":\"REPLY_SENTENCE\",\"sessionId\":\"s\",\"turnIndex\":1,\"index\":2,\"text\":\"Nice.\"}", AiEvent.class);
        assertEquals(Integer.valueOf(2), sentence.index);
        assertEquals("Nice.", sentence.text);

        AiEvent end = gson.fromJson("{\"type\":\"REPLY_END\",\"sessionId\":\"s\",\"turnIndex\":1,\"text\":\"Nice. Next?\",\"sentenceCount\":2}", AiEvent.class);
        assertEquals(Integer.valueOf(2), end.sentenceCount);

        AiEvent correction = gson.fromJson("{\"type\":\"CORRECTION\",\"sessionId\":\"s\",\"turnIndex\":1,\"original\":\"I goes\",\"corrected\":\"I go\","
                + "\"explanationVi\":\"Chia dong tu\",\"errorType\":\"GRAMMAR\"}", AiEvent.class);
        assertEquals("I go", correction.corrected);
        assertEquals("GRAMMAR", correction.errorType);

        AiEvent hint = gson.fromJson("{\"type\":\"HINT\",\"sessionId\":\"s\",\"source\":\"AI\",\"phrases\":[\"A\",\"B\"],"
                + "\"suggestions\":[{\"text\":\"A\",\"noteVi\":\"dung khi...\"},{\"text\":\"B\"}]}", AiEvent.class);
        assertEquals("AI", hint.source);
        assertEquals(2, hint.suggestions.size());
        assertEquals("dung khi...", hint.suggestions.get(0).noteVi);
        assertNull(hint.suggestions.get(1).noteVi);

        AiEvent interrupted = gson.fromJson("{\"type\":\"INTERRUPTED\",\"sessionId\":\"s\",\"turnIndex\":1,\"cancelled\":true}", AiEvent.class);
        assertTrue(interrupted.cancelled);

        AiEvent limit = gson.fromJson("{\"type\":\"LIMIT_REACHED\",\"sessionId\":\"s\",\"clientTurnId\":\"c5\",\"reason\":\"MAX_TURNS\"}", AiEvent.class);
        assertEquals("MAX_TURNS", limit.reason);
        assertNull(limit.turnIndex);

        AiEvent error = gson.fromJson("{\"type\":\"ERROR\",\"sessionId\":\"s\",\"turnIndex\":1,\"code\":\"AI_UNAVAILABLE\",\"message\":\"x\"}", AiEvent.class);
        assertEquals("AI_UNAVAILABLE", error.code);
    }

    @Test
    public void okFeedbackIsParsed() {
        AiFeedback f = gson.fromJson("{\"status\":\"OK\",\"scoreTotal\":78,\"scoreGrammar\":70,\"scoreVocab\":80,\"scoreFluency\":75,\"scorePronunciation\":null,"
                + "\"label\":\"GOOD\",\"wpm\":112.5,\"wordCount\":90,\"errorCount\":1,"
                + "\"errors\":[{\"original\":\"I goes\",\"corrected\":\"I go\",\"explanationVi\":\"Chia dong tu\"}],"
                + "\"vocabCommentVi\":\"tot\",\"newWords\":[{\"word\":\"bill\",\"meaningVi\":\"hoa don\",\"example\":\"The bill, please.\"}],"
                + "\"strengths\":[\"tu nhien\"],\"recurringErrors\":[{\"type\":\"GRAMMAR\",\"example\":\"I goes\",\"tipVi\":\"x\"}],"
                + "\"suggestion\":\"luyen them\",\"previousScore\":70,\"deltaVsPrevious\":8,\"levelUp\":{\"fromLevel\":\"B1\",\"toLevel\":\"B2\"}}", AiFeedback.class);
        assertEquals("OK", f.status);
        assertEquals(Integer.valueOf(78), f.scoreTotal);
        assertNull(f.scorePronunciation);
        assertEquals(Double.valueOf(112.5), f.wpm);
        assertEquals("I go", f.errors.get(0).corrected);
        assertEquals("bill", f.newWords.get(0).word);
        assertEquals(Integer.valueOf(8), f.deltaVsPrevious);
        assertEquals("B2", f.levelUp.toLevel);
    }

    @Test
    public void pendingFeedbackHasNoScores() {
        AiFeedback f = gson.fromJson("{\"status\":\"PENDING\"}", AiFeedback.class);
        assertEquals("PENDING", f.status);
        assertNull(f.scoreTotal);
        assertNull(f.errors);
        assertNull(f.levelUp);
    }

    @Test
    public void memoryAndProgressSkillsAreParsed() {
        AiMemory m = gson.fromJson("{\"enabled\":true,\"summary\":\"Likes football.\",\"frequentErrors\":[\"articles\"],\"vocabToReview\":[\"bill\"],"
                + "\"interests\":[\"football\"],\"updatedAt\":\"2026-11-18T08:00:00Z\"}", AiMemory.class);
        assertTrue(m.enabled);
        assertEquals("Likes football.", m.summary);
        assertEquals("football", m.interests.get(0));

        AiMemory empty = gson.fromJson("{\"enabled\":true,\"summary\":null,\"frequentErrors\":[],\"vocabToReview\":[],\"interests\":[]}", AiMemory.class);
        assertNull(empty.summary);

        ProgressResponse p = gson.fromJson("{\"skills\":{\"grammar\":{\"thisWeek\":74,\"lastWeek\":70,\"change\":4},"
                + "\"vocabulary\":{\"thisWeek\":60,\"lastWeek\":null,\"change\":null},\"fluency\":{\"thisWeek\":null,\"lastWeek\":null,\"change\":null},"
                + "\"pronunciation\":null,\"sessionsThisWeek\":3,\"sessionsLastWeek\":5,\"thisWeekStart\":\"2026-11-16\",\"lastWeekStart\":\"2026-11-09\"}}",
                ProgressResponse.class);
        assertEquals(Integer.valueOf(4), p.skills.grammar.change);
        assertNull(p.skills.vocabulary.change);
        assertNull(p.skills.pronunciation);
        assertEquals(3, p.skills.sessionsThisWeek);
        assertNull(gson.fromJson("{}", ProgressResponse.class).skills);
    }

    @Test
    public void commandsAreSentWithTheFieldNamesTheServerExpects() {
        JsonObject say = gson.toJsonTree(new AiSayRequest("sid", "Hello there", 0.92, 6.5, "t1")).getAsJsonObject();
        assertEquals("sid", say.get("sessionId").getAsString());
        assertEquals("Hello there", say.get("text").getAsString());
        assertEquals(0.92, say.get("sttConfidence").getAsDouble(), 1e-9);
        assertEquals(6.5, say.get("speakingSeconds").getAsDouble(), 1e-9);
        assertEquals("t1", say.get("clientTurnId").getAsString());

        // máy không cho độ tin cậy: trường bị bỏ khỏi JSON (server hiểu là null)
        JsonObject noConfidence = gson.toJsonTree(new AiSayRequest("sid", "Hi", null, null, "t2")).getAsJsonObject();
        assertFalse(noConfidence.has("sttConfidence"));
        assertFalse(noConfidence.has("speakingSeconds"));

        JsonObject ref = gson.toJsonTree(new AiSessionRef("sid")).getAsJsonObject();
        assertEquals(1, ref.size());
        assertEquals("sid", ref.get("sessionId").getAsString());

        JsonObject start = gson.toJsonTree(new StartAiSessionRequest("ordering_food", "IMMEDIATE")).getAsJsonObject();
        assertEquals("ordering_food", start.get("scenario").getAsString());
        assertEquals("IMMEDIATE", start.get("correctionMode").getAsString());
    }
}

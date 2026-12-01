package com.example.pairup.ai;

import static org.junit.Assert.assertEquals;

import com.example.pairup.network.ApiModels.AiSession;
import com.example.pairup.network.ApiModels.AiTurn;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.Test;

public class ConversationHistoryTest {

    private static AiTurn turn(String learner, String ai) {
        AiTurn t = new AiTurn();
        t.learnerText = learner;
        t.aiReply = ai;
        return t;
    }

    private static AiSession session(String id, String status, String start, String end, int speaking) {
        AiSession s = new AiSession();
        s.id = id;
        s.status = status;
        s.startedAt = start;
        s.endedAt = end;
        s.speakingSeconds = speaking;
        return s;
    }

    private static String text(List<ConversationHistory.Entry> entries) {
        return entries.stream().map(e -> e.learnerText.isEmpty() ? "AI:" + e.aiText : "ME:" + e.learnerText)
                .collect(Collectors.joining("|"));
    }

    @Test
    public void keepsOrderAndDoesNotRepeatTheLineInTheWelcome() {
        List<AiTurn> turns = Arrays.asList(turn("hi", "Hello."), turn("a table", "For how many?"));
        assertEquals("ME:hi|AI:Hello.|ME:a table",
                text(ConversationHistory.fromTurns(turns, "Welcome back! Let's pick up where we left off. For how many?")));
        assertEquals("ME:hi|AI:Hello.|ME:a table|AI:For how many?",
                text(ConversationHistory.fromTurns(turns, "Welcome back!")));
    }

    @Test
    public void rememberedClockWinsAndStopsThere() {
        List<AiSession> chain = Arrays.asList(
                session("b", "ENDED", "2026-11-30T01:00:00Z", "2026-11-30T01:02:00Z", 30),
                session("a", "ENDED", "2026-11-29T01:00:00Z", "2026-11-29T01:05:00Z", 90));
        assertEquals(420, ConversationHistory.secondsBefore(chain, id -> 0));
        assertEquals(500, ConversationHistory.secondsBefore(chain, id -> id.equals("b") ? 500 : 0));
        assertEquals(320, ConversationHistory.secondsBefore(chain, id -> id.equals("a") ? 200 : 0));
    }

    @Test
    public void abandonedOrTooLongSessionsCountSpeakingOnly() {
        List<AiSession> chain = Arrays.asList(
                session("b", "ABANDONED", "2026-11-30T01:00:00Z", "2026-11-30T01:30:00Z", 25),
                session("a", "ENDED", "2026-11-29T01:00:00Z", "2026-11-29T09:00:00Z", 40));
        assertEquals(65, ConversationHistory.secondsBefore(chain, id -> 0));
    }
}

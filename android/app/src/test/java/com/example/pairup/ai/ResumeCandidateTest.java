package com.example.pairup.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.pairup.network.ApiModels.AiSession;

import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

public class ResumeCandidateTest {

    private static AiSession session(String id, String status, int turns, String resumedFrom) {
        AiSession s = new AiSession();
        s.id = id;
        s.status = status;
        s.turnCount = turns;
        s.resumedFromId = resumedFrom;
        return s;
    }

    @Test
    public void emptyOrNullListHasNoCandidate() {
        assertNull(ResumeCandidate.pick(null));
        assertNull(ResumeCandidate.pick(Collections.emptyList()));
    }

    @Test
    public void picksTheNewestSessionWithTurns() {
        AiSession picked = ResumeCandidate.pick(Arrays.asList(
                session("c", "ENDED", 0, null), session("b", "ENDED", 3, null), session("a", "ENDED", 5, null)));
        assertEquals("b", picked.id);
    }

    @Test
    public void sessionsWithoutTurnsAreNeverCandidates() {
        assertNull(ResumeCandidate.pick(Arrays.asList(session("b", "ENDED", 0, null), session("a", "ABANDONED", 0, null))));
    }

    @Test
    public void alreadyResumedSessionHasNothingToContinue() {
        // b đã được tiếp tục bằng c (c chưa có lượt nào): không đưa b ra, cũng không lùi về a
        assertNull(ResumeCandidate.pick(Arrays.asList(session("c", "ENDED", 0, "b"), session("b", "ENDED", 3, null), session("a", "ENDED", 5, null))));
    }

    @Test
    public void theResumingSessionItselfIsTheCandidateOnceItHasTurns() {
        AiSession picked = ResumeCandidate.pick(Arrays.asList(session("c", "ENDED", 2, "b"), session("b", "ENDED", 3, null)));
        assertEquals("c", picked.id);
    }

    @Test
    public void activeSessionWithTurnsIsACandidateAndKnowsItIsActive() {
        AiSession picked = ResumeCandidate.pick(Collections.singletonList(session("a", "ACTIVE", 2, null)));
        assertEquals("a", picked.id);
        assertTrue(ResumeCandidate.isActive(picked));
        assertFalse(ResumeCandidate.isActive(session("b", "ENDED", 1, null)));
    }

    @Test
    public void brokenEntriesAreSkipped() {
        AiSession noId = session(null, "ENDED", 4, null);
        assertEquals("a", ResumeCandidate.pick(Arrays.asList(null, noId, session("a", "ENDED", 1, null))).id);
    }
}

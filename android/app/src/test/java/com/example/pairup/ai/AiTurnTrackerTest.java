package com.example.pairup.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.pairup.network.ApiModels.AiEvent;

import org.junit.Test;

public class AiTurnTrackerTest {

    private static AiEvent ack(int turn, String clientTurnId) {
        AiEvent e = new AiEvent();
        e.type = "ACK";
        e.turnIndex = turn;
        e.clientTurnId = clientTurnId;
        return e;
    }

    private static AiEvent sentence(int turn, int index, String text) {
        AiEvent e = new AiEvent();
        e.type = "REPLY_SENTENCE";
        e.turnIndex = turn;
        e.index = index;
        e.text = text;
        return e;
    }

    private static AiEvent end(int turn) {
        AiEvent e = new AiEvent();
        e.type = "REPLY_END";
        e.turnIndex = turn;
        e.text = "full";
        return e;
    }

    private static AiEvent correction(int turn, String original, String corrected) {
        AiEvent e = new AiEvent();
        e.type = "CORRECTION";
        e.turnIndex = turn;
        e.original = original;
        e.corrected = corrected;
        e.explanationVi = "giai thich";
        return e;
    }

    private static AiEvent error(Integer turn) {
        AiEvent e = new AiEvent();
        e.type = "ERROR";
        e.turnIndex = turn;
        e.code = "AI_UNAVAILABLE";
        return e;
    }

    private static AiEvent interrupted(Integer turn, boolean cancelled) {
        AiEvent e = new AiEvent();
        e.type = "INTERRUPTED";
        e.turnIndex = turn;
        e.cancelled = cancelled;
        return e;
    }

    @Test
    public void normalTurnInOrder() {
        AiTurnTracker t = new AiTurnTracker();
        t.begin("c0");
        assertTrue(t.isWaiting());
        assertTrue(t.onAck(ack(0, "c0")));
        assertEquals(0, t.lastUserTurn());
        assertEquals("Hello.", t.onSentence(sentence(0, 0, "Hello.")));
        assertEquals("How are you?", t.onSentence(sentence(0, 1, "How are you?")));
        assertTrue(t.onEnd(end(0)));
        assertFalse(t.isWaiting());
    }

    @Test
    public void replyBeforeAckIsStillAccepted() {
        AiTurnTracker t = new AiTurnTracker();
        t.begin("c0");
        assertEquals("Hello.", t.onSentence(sentence(0, 0, "Hello.")));
        assertTrue(t.onAck(ack(0, "c0")));
        assertEquals("Next.", t.onSentence(sentence(0, 1, "Next.")));
        assertTrue(t.onEnd(end(0)));
    }

    @Test
    public void ackWithOtherClientTurnIdIsIgnored() {
        AiTurnTracker t = new AiTurnTracker();
        t.begin("c1");
        assertFalse(t.onAck(ack(0, "old")));
        assertEquals(-1, t.lastUserTurn());
        assertFalse(t.onAck(ack(0, null)));
    }

    @Test
    public void sentencesAreOnlyAcceptedOnceAndInOrder() {
        AiTurnTracker t = new AiTurnTracker();
        t.begin("c0");
        t.onAck(ack(0, "c0"));
        assertNotNull(t.onSentence(sentence(0, 0, "A")));
        assertNull(t.onSentence(sentence(0, 0, "A")));          // lặp
        assertNotNull(t.onSentence(sentence(0, 1, "B")));
        assertNull(t.onSentence(sentence(0, 0, "A")));          // cũ hơn
    }

    @Test
    public void staleEventsOfAnEarlierTurnAreDropped() {
        AiTurnTracker t = new AiTurnTracker();
        t.begin("c0");
        t.onAck(ack(0, "c0"));
        t.onSentence(sentence(0, 0, "A"));
        assertTrue(t.onEnd(end(0)));

        t.begin("c1");
        // câu muộn của lượt 0 đến trước cả ACK của lượt 1: phải bỏ
        assertNull(t.onSentence(sentence(0, 1, "late")));
        assertFalse(t.onEnd(end(0)));
        assertTrue(t.isWaiting());
        assertTrue(t.onAck(ack(1, "c1")));
        assertEquals("B", t.onSentence(sentence(1, 0, "B")));
        assertNull(t.onSentence(sentence(0, 1, "late")));
        assertTrue(t.onEnd(end(1)));
    }

    @Test
    public void nothingIsAcceptedWhenNotWaiting() {
        AiTurnTracker t = new AiTurnTracker();
        assertNull(t.onSentence(sentence(0, 0, "A")));
        assertFalse(t.onEnd(end(0)));
        assertFalse(t.onAck(ack(0, "c0")));
        t.begin("c0");
        t.onAck(ack(0, "c0"));
        t.onEnd(end(0));
        assertNull(t.onSentence(sentence(0, 5, "after end")));
    }

    @Test
    public void sentenceWithMissingFieldsIsIgnored() {
        AiTurnTracker t = new AiTurnTracker();
        t.begin("c0");
        AiEvent noText = sentence(0, 0, null);
        AiEvent noIndex = sentence(0, 0, "x");
        noIndex.index = null;
        AiEvent noTurn = sentence(0, 0, "x");
        noTurn.turnIndex = null;
        assertNull(t.onSentence(noText));
        assertNull(t.onSentence(noIndex));
        assertNull(t.onSentence(noTurn));
        assertEquals("ok", t.onSentence(sentence(0, 0, "ok")));
    }

    @Test
    public void errorEndsTheWaitAndAllowsSpeakingAgain() {
        AiTurnTracker t = new AiTurnTracker();
        t.begin("c0");
        t.onAck(ack(0, "c0"));
        assertTrue(t.onError(error(0)));
        assertFalse(t.isWaiting());
        t.begin("c1");
        assertTrue(t.onAck(ack(1, "c1")));
        assertEquals("fine", t.onSentence(sentence(1, 0, "fine")));
    }

    @Test
    public void errorOfAnotherTurnIsIgnoredButTurnlessErrorEndsTheWait() {
        AiTurnTracker t = new AiTurnTracker();
        t.begin("c0");
        t.onAck(ack(0, "c0"));
        assertFalse(t.onError(error(5)));
        assertTrue(t.isWaiting());
        assertTrue(t.onError(error(null)));
        assertFalse(t.isWaiting());
        assertFalse(t.onError(error(null)));
    }

    @Test
    public void interruptCancelsTheTurnAndDropsItsLateSentences() {
        AiTurnTracker t = new AiTurnTracker();
        t.begin("c0");
        t.onAck(ack(0, "c0"));
        assertTrue(t.onInterrupted(interrupted(0, true)));
        assertFalse(t.isWaiting());
        t.begin("c1");
        assertNull(t.onSentence(sentence(0, 0, "late")));
        assertEquals("new", t.onSentence(sentence(1, 0, "new")));
    }

    @Test
    public void interruptWithNothingToCancelChangesNothing() {
        AiTurnTracker t = new AiTurnTracker();
        t.begin("c0");
        t.onAck(ack(0, "c0"));
        assertFalse(t.onInterrupted(interrupted(null, false)));
        assertTrue(t.isWaiting());
    }

    @Test
    public void interruptBeforeAckUsesTheTurnIndexOfTheEvent() {
        AiTurnTracker t = new AiTurnTracker();
        t.begin("c0");
        assertTrue(t.onInterrupted(interrupted(0, true)));
        t.begin("c1");
        assertNull(t.onSentence(sentence(0, 0, "late")));
    }

    @Test
    public void rejectedTurnStopsTheWait() {
        AiTurnTracker t = new AiTurnTracker();
        t.begin("c0");
        t.onRejected();
        assertFalse(t.isWaiting());
        assertEquals(-1, t.lastUserTurn());
    }

    @Test
    public void correctionsAreKeptPerTurnEvenWhenTheyArriveLate() {
        AiTurnTracker t = new AiTurnTracker();
        t.begin("c0");
        t.onAck(ack(0, "c0"));
        t.onEnd(end(0));
        assertNull(t.correctionFor(0));
        assertEquals(0, t.onCorrection(correction(0, "I goes", "I go")));
        TutorCorrection c = t.correctionFor(0);
        assertNotNull(c);
        assertEquals("I goes", c.getOriginal());
        assertEquals("I go", c.getCorrected());
        assertEquals("giai thich", c.getExplanation());
        assertNull(t.correctionFor(1));
    }

    @Test
    public void correctionBeforeAckIsKept() {
        AiTurnTracker t = new AiTurnTracker();
        t.begin("c0");
        assertEquals(0, t.onCorrection(correction(0, "a", "b")));
        t.onAck(ack(0, "c0"));
        assertNotNull(t.correctionFor(t.lastUserTurn()));
    }

    @Test
    public void incompleteCorrectionIsIgnored() {
        AiTurnTracker t = new AiTurnTracker();
        AiEvent e = correction(0, null, "b");
        assertEquals(-1, t.onCorrection(e));
        AiEvent noTurn = correction(0, "a", "b");
        noTurn.turnIndex = null;
        assertEquals(-1, t.onCorrection(noTurn));
        AiEvent noExplanation = correction(2, "a", "b");
        noExplanation.explanationVi = null;
        assertEquals(2, t.onCorrection(noExplanation));
        assertEquals("", t.correctionFor(2).getExplanation());
    }
}

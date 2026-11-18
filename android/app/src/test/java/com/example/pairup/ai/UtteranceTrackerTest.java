package com.example.pairup.ai;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UtteranceTrackerTest {

    @Test
    public void queueIsDoneOnlyWhenTheLastSentenceFinishes() {
        UtteranceTracker t = new UtteranceTracker();
        assertTrue(t.begin("a", true));
        assertFalse(t.begin("b", false));
        assertFalse(t.begin("c", false));
        assertFalse(t.finish("a"));
        assertFalse(t.finish("b"));
        assertTrue(t.finish("c"));
        assertTrue(t.isEmpty());
    }

    @Test
    public void flushedSentencesDoNotEndTheNewQueue() {
        UtteranceTracker t = new UtteranceTracker();
        t.begin("old1", true);
        t.begin("old2", false);
        assertTrue(t.begin("new", true));            // thay hàng đợi
        assertFalse(t.finish("old1"));               // báo stop muộn của câu cũ
        assertFalse(t.finish("old2"));
        assertFalse(t.isEmpty());
        assertTrue(t.finish("new"));
    }

    @Test
    public void enqueueOnAnEmptyQueueStartsAgain() {
        UtteranceTracker t = new UtteranceTracker();
        t.begin("a", true);
        assertTrue(t.finish("a"));
        assertTrue(t.begin("b", false));
    }

    @Test
    public void unknownOrRepeatedFinishIsIgnored() {
        UtteranceTracker t = new UtteranceTracker();
        t.begin("a", true);
        assertFalse(t.finish("zzz"));
        assertTrue(t.finish("a"));
        assertFalse(t.finish("a"));
    }

    @Test
    public void clearReportsWhetherThereWasWork() {
        UtteranceTracker t = new UtteranceTracker();
        assertFalse(t.clear());
        t.begin("a", true);
        assertTrue(t.clear());
        assertTrue(t.isEmpty());
        assertFalse(t.finish("a"));
    }
}

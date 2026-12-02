package com.example.pairup.ai;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class TranscriptMergerTest {

    @Test
    public void appendsNewChunkWithSpace() {
        assertEquals("let me get coffee", TranscriptMerger.append("let me get", "coffee"));
    }

    @Test
    public void emptyPartsReturnTheOther() {
        assertEquals("hello", TranscriptMerger.append("", "hello"));
        assertEquals("hello", TranscriptMerger.append("hello", ""));
        assertEquals("", TranscriptMerger.append("", ""));
    }

    @Test
    public void ignoresChunkAlreadyInSentence() {
        assertEquals("let me get coffee", TranscriptMerger.append("let me get coffee", "coffee"));
        assertEquals("let me get coffee", TranscriptMerger.append("let me get coffee", "get coffee"));
    }

    @Test
    public void replacesWhenEngineReturnsWholeSentenceAgain() {
        assertEquals("let me get coffee",
                TranscriptMerger.append("let me get", "let me get coffee"));
        assertEquals("Let me get coffee.",
                TranscriptMerger.append("let me get", "Let me get coffee."));
    }

    @Test
    public void mergesOverlappingWordsAtBoundary() {
        assertEquals("let me get coffee now",
                TranscriptMerger.append("let me get", "get coffee now"));
        assertEquals("I would like a table near the window",
                TranscriptMerger.append("I would like a table", "table near the window"));
    }

    @Test
    public void dropsSingleRepeatedWordButKeepsRealWords() {
        assertEquals("coffee", TranscriptMerger.append("coffee", "coffee"));
        assertEquals("coffee please", TranscriptMerger.append("coffee", "please"));
        // Nói lắp / engine lặp đúng một từ ở ranh giới thì chỉ giữ một.
        assertEquals("and", TranscriptMerger.append("and", "and"));
    }

    @Test
    public void keepsPunctuationAndCollapsesSpaces() {
        assertEquals("Hello, how are you?",
                TranscriptMerger.append("Hello,", "  how   are you? "));
    }

    @Test
    public void doesNotMergeShortAccidentalOverlap() {
        // "it" trùng nhưng hai đoạn là hai câu khác nhau: giữ đủ cả hai.
        assertEquals("I like it. It is fun.",
                TranscriptMerger.append("I like it.", "It is fun."));
    }
}

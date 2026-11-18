package com.example.pairup.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.pairup.network.ApiModels.AiFeedback;
import com.example.pairup.network.ApiModels.AiFeedbackError;
import com.example.pairup.network.ApiModels.AiLevelUp;
import com.example.pairup.network.ApiModels.AiNewWord;

import java.util.Arrays;

import org.junit.Test;

public class PracticeResultTest {

    private static AiFeedbackError error(String original, String corrected, String explanation) {
        AiFeedbackError e = new AiFeedbackError();
        e.original = original;
        e.corrected = corrected;
        e.explanationVi = explanation;
        return e;
    }

    private static AiNewWord word(String w) {
        AiNewWord n = new AiNewWord();
        n.word = w;
        return n;
    }

    @Test
    public void okFeedbackIsMappedFieldByField() {
        AiFeedback fb = new AiFeedback();
        fb.status = "OK";
        fb.scoreTotal = 82;
        fb.wpm = 117.6;
        fb.errorCount = 2;
        fb.errors = Arrays.asList(error("I goes", "I go", "chia dong tu"), error("a orange", "an orange", ""));
        fb.newWords = Arrays.asList(word("appetizer"), word("bill"));
        fb.suggestion = "luyen them";
        fb.deltaVsPrevious = 5;
        fb.strengths = Arrays.asList("tu nhien");
        fb.vocabCommentVi = "tot";
        AiLevelUp up = new AiLevelUp();
        up.fromLevel = "B1";
        up.toLevel = "B2";
        fb.levelUp = up;

        PracticeResult r = PracticeResult.from(fb);
        assertTrue(r.isOk());
        assertFalse(r.isPending());
        assertEquals(82, r.getScore());
        assertEquals(118, r.getWordsPerMinute());
        assertEquals(2, r.getMistakes());
        assertEquals(2, r.getNewWords());
        assertEquals(Arrays.asList("appetizer", "bill"), r.getVocabulary());
        assertEquals(2, r.getCorrections().size());
        assertEquals("I goes", r.getCorrections().get(0).getOriginal());
        assertEquals("chia dong tu", r.getCorrections().get(0).getExplanation());
        assertEquals("luyen them", r.getTip());
        assertEquals(Integer.valueOf(5), r.getDeltaVsPrevious());
        assertEquals("B2", r.getLevelUpTo());
        assertEquals(Arrays.asList("tu nhien"), r.getStrengths());
        assertEquals("tot", r.getVocabComment());
    }

    @Test
    public void missingFieldsGetSafeDefaults() {
        AiFeedback fb = new AiFeedback();
        fb.status = "OK";
        PracticeResult r = PracticeResult.from(fb);
        assertEquals(0, r.getScore());
        assertEquals(0, r.getWordsPerMinute());
        assertEquals(0, r.getMistakes());
        assertEquals(0, r.getNewWords());
        assertTrue(r.getCorrections().isEmpty());
        assertEquals("", r.getTip());
        assertNull(r.getDeltaVsPrevious());
        assertNull(r.getLevelUpTo());
        assertTrue(r.getStrengths().isEmpty());
    }

    @Test
    public void mistakeCountFallsBackToTheListedErrors() {
        AiFeedback fb = new AiFeedback();
        fb.status = "OK";
        fb.errors = Arrays.asList(error("a", "b", null), error("c", "d", null));
        PracticeResult r = PracticeResult.from(fb);
        assertEquals(2, r.getMistakes());
        assertEquals("", r.getCorrections().get(0).getExplanation());
    }

    @Test
    public void scoreIsClampedAndBrokenEntriesAreSkipped() {
        AiFeedback fb = new AiFeedback();
        fb.status = "OK";
        fb.scoreTotal = 140;
        fb.errors = Arrays.asList(error(null, "b", "x"), null, error("a", "b", "x"));
        fb.newWords = Arrays.asList(word(null), word(""), null, word("ok"));
        fb.strengths = Arrays.asList("", null, "good");
        PracticeResult r = PracticeResult.from(fb);
        assertEquals(100, r.getScore());
        assertEquals(1, r.getCorrections().size());
        assertEquals(Arrays.asList("ok"), r.getVocabulary());
        assertEquals(Arrays.asList("good"), r.getStrengths());
        fb.scoreTotal = -5;
        assertEquals(0, PracticeResult.from(fb).getScore());
    }

    @Test
    public void statusesPendingInsufficientFailedAndUnknown() {
        AiFeedback fb = new AiFeedback();
        fb.status = "PENDING";
        assertTrue(PracticeResult.from(fb).isPending());
        fb.status = "INSUFFICIENT";
        PracticeResult insufficient = PracticeResult.from(fb);
        assertEquals(PracticeResult.INSUFFICIENT, insufficient.getStatus());
        assertFalse(insufficient.isOk());
        assertFalse(insufficient.isPending());
        fb.status = "FAILED";
        assertEquals(PracticeResult.FAILED, PracticeResult.from(fb).getStatus());
        fb.status = "SOMETHING_NEW";
        assertEquals(PracticeResult.FAILED, PracticeResult.from(fb).getStatus());
        fb.status = null;
        assertEquals(PracticeResult.FAILED, PracticeResult.from(fb).getStatus());
    }
}

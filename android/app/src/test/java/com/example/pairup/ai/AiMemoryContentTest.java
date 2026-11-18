package com.example.pairup.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.pairup.network.ApiModels.AiMemory;

import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

public class AiMemoryContentTest {

    private static AiMemory memory(String summary, String[] errors, String[] vocab, String[] interests) {
        AiMemory m = new AiMemory();
        m.enabled = true;
        m.summary = summary;
        m.frequentErrors = errors == null ? null : Arrays.asList(errors);
        m.vocabToReview = vocab == null ? null : Arrays.asList(vocab);
        m.interests = interests == null ? null : Arrays.asList(interests);
        return m;
    }

    @Test
    public void nothingStoredIsEmpty() {
        assertTrue(AiMemoryContent.isEmpty(null));
        assertTrue(AiMemoryContent.isEmpty(memory(null, new String[0], new String[0], new String[0])));
        assertTrue(AiMemoryContent.isEmpty(memory("   ", null, null, null)));
        assertTrue(AiMemoryContent.isEmpty(memory(null, new String[] {"", " "}, new String[] {null}, new String[0])));
    }

    @Test
    public void anyContentMakesItNotEmpty() {
        assertFalse(AiMemoryContent.isEmpty(memory("Likes football.", null, null, null)));
        assertFalse(AiMemoryContent.isEmpty(memory(null, new String[] {"articles"}, null, null)));
        assertFalse(AiMemoryContent.isEmpty(memory(null, null, new String[] {"bill"}, null)));
        assertFalse(AiMemoryContent.isEmpty(memory(null, null, null, new String[] {"football"})));
    }

    @Test
    public void summaryIsTrimmed() {
        assertEquals("", AiMemoryContent.summaryOf(null));
        assertEquals("", AiMemoryContent.summaryOf(memory(null, null, null, null)));
        assertEquals("Likes football.", AiMemoryContent.summaryOf(memory("  Likes football.\n", null, null, null)));
    }

    @Test
    public void cleanDropsBlanksAndTrims() {
        assertEquals(Collections.emptyList(), AiMemoryContent.clean(null));
        assertEquals(Arrays.asList("articles", "past tense"), AiMemoryContent.clean(Arrays.asList(" articles ", null, "", "past tense", "  ")));
    }
}

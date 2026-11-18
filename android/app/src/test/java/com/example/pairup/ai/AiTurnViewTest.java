package com.example.pairup.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.pairup.network.ApiModels.AiTurn;
import com.google.gson.Gson;
import com.google.gson.JsonObject;

import org.junit.Test;

public class AiTurnViewTest {

    private final Gson gson = new Gson();

    private AiTurn turn(String json) {
        return gson.fromJson(json, AiTurn.class);
    }

    @Test
    public void turnWithAnErrorHasACorrection() {
        AiTurn t = turn("{\"turnIndex\":1,\"learnerText\":\"I goes home\",\"aiReply\":\"Okay.\",\"correction\":{\"has_error\":true,\"error_count\":1,"
                + "\"error_type\":\"GRAMMAR\",\"corrected\":\"I go home\",\"explanation_vi\":\"Chia dong tu\",\"confidence\":0.9}}");
        AiTurnView v = AiTurnView.from(t);
        assertEquals("I goes home", v.learnerText);
        assertEquals("Okay.", v.aiReply);
        assertNotNull(v.correction);
        assertEquals("I go home", v.correction.getCorrected());
        assertEquals("Chia dong tu", v.correction.getExplanation());
        assertFalse(v.isEmpty());
    }

    @Test
    public void noErrorOrNoCorrectionMeansNoCard() {
        assertNull(AiTurnView.from(turn("{\"turnIndex\":0,\"learnerText\":\"Hello\",\"aiReply\":\"Hi\",\"correction\":{\"has_error\":false,\"error_count\":0}}")).correction);
        assertNull(AiTurnView.from(turn("{\"turnIndex\":0,\"learnerText\":\"Hello\",\"aiReply\":\"Hi\",\"correction\":null}")).correction);
        assertNull(AiTurnView.from(turn("{\"turnIndex\":0,\"learnerText\":\"Hello\",\"aiReply\":\"Hi\"}")).correction);
    }

    @Test
    public void errorWithoutCorrectedSentenceOrWithBrokenTypesIsIgnored() {
        assertNull(AiTurnView.from(turn("{\"correction\":{\"has_error\":true,\"corrected\":\"  \",\"explanation_vi\":\"x\"}}")).correction);
        assertNull(AiTurnView.from(turn("{\"correction\":{\"has_error\":\"maybe\",\"corrected\":\"a\"}}")).correction);
        assertNull(AiTurnView.from(turn("{\"correction\":{\"has_error\":true,\"corrected\":{\"a\":1}}}")).correction);
    }

    @Test
    public void missingExplanationBecomesEmpty() {
        AiTurnView v = AiTurnView.from(turn("{\"learnerText\":\"a\",\"correction\":{\"has_error\":true,\"corrected\":\"b\"}}"));
        assertEquals("", v.correction.getExplanation());
    }

    @Test
    public void deletedContentIsEmpty() {
        AiTurnView v = AiTurnView.from(turn("{\"turnIndex\":2,\"learnerText\":null,\"aiReply\":null,\"correction\":null}"));
        assertTrue(v.isEmpty());
        assertEquals("", v.learnerText);
        assertEquals("", v.aiReply);
        // chỉ còn lời gia sư: vẫn hiện
        assertFalse(AiTurnView.from(turn("{\"learnerText\":null,\"aiReply\":\"Welcome\"}")).isEmpty());
    }

    @Test
    public void correctionJsonObjectParsesDirectly() {
        JsonObject json = gson.fromJson("{\"has_error\":true,\"corrected\":\"x\",\"explanation_vi\":\"y\"}", JsonObject.class);
        assertEquals("x", AiTurnView.correctionOf(json).getCorrected());
        assertNull(AiTurnView.correctionOf(null));
    }
}

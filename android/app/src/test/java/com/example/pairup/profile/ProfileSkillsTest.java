package com.example.pairup.profile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.pairup.network.ApiModels.AverageSkills;
import com.example.pairup.network.ApiModels.ProgressResponse;
import com.example.pairup.progress.SkillRows.Kind;
import com.google.gson.Gson;

import java.util.List;

import org.junit.Test;

public class ProfileSkillsTest {

    private static AverageSkills skills(Integer pron, Integer grammar, Integer vocab, Integer fluency) {
        AverageSkills s = new AverageSkills();
        s.pronunciation = pron;
        s.grammar = grammar;
        s.vocabulary = vocab;
        s.fluency = fluency;
        s.sessions = 5;
        return s;
    }

    @Test
    public void nullOrAllEmptyGivesNoRows() {
        assertTrue(ProfileSkills.build(null).isEmpty());
        assertTrue(ProfileSkills.build(skills(null, null, null, null)).isEmpty());
    }

    @Test
    public void fourRowsInFigmaOrderThenFluency() {
        List<ProfileSkills.Row> rows = ProfileSkills.build(skills(78, 62, 70, 75));
        assertEquals(4, rows.size());
        assertEquals(Kind.PRONUNCIATION, rows.get(0).kind);
        assertEquals(Kind.GRAMMAR, rows.get(1).kind);
        assertEquals(Kind.VOCABULARY, rows.get(2).kind);
        assertEquals(Kind.FLUENCY, rows.get(3).kind);
        assertEquals(Integer.valueOf(78), rows.get(0).score);
        assertEquals(62, rows.get(1).progress());
    }

    @Test
    public void skillWithoutSampleShowsEmptyBarNotZeroScore() {
        List<ProfileSkills.Row> rows = ProfileSkills.build(skills(null, 62, 70, 75));
        assertEquals(4, rows.size());
        assertNull(rows.get(0).score);
        assertEquals(0, rows.get(0).progress());
    }

    @Test
    public void progressIsClampedToTheBar() {
        List<ProfileSkills.Row> rows = ProfileSkills.build(skills(140, -5, 100, 0));
        assertEquals(100, rows.get(0).progress());
        assertEquals(0, rows.get(1).progress());
        assertEquals(100, rows.get(2).progress());
        assertEquals(0, rows.get(3).progress());
    }

    @Test
    public void jsonFromServerIsParsed() {
        ProgressResponse p = new Gson().fromJson("{\"averageSkills\":{\"grammar\":62,\"vocabulary\":70,\"fluency\":null,\"pronunciation\":78,\"sessions\":6}}",
                ProgressResponse.class);
        assertEquals(Integer.valueOf(62), p.averageSkills.grammar);
        assertNull(p.averageSkills.fluency);
        assertEquals(6, p.averageSkills.sessions);
        assertNull(new Gson().fromJson("{}", ProgressResponse.class).averageSkills);
        // server cũ chưa có trường: hồ sơ ghi "chưa có", không lỗi
        assertTrue(ProfileSkills.build(new Gson().fromJson("{}", ProgressResponse.class).averageSkills).isEmpty());
    }
}

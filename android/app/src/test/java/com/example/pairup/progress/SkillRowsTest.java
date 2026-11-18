package com.example.pairup.progress;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.pairup.network.ApiModels.ProgressSkills;
import com.example.pairup.network.ApiModels.Skill;

import java.util.List;

import org.junit.Test;

public class SkillRowsTest {

    private static Skill skill(Integer now, Integer before, Integer change) {
        Skill s = new Skill();
        s.thisWeek = now;
        s.lastWeek = before;
        s.change = change;
        return s;
    }

    @Test
    public void nullOrEmptySkillsGiveNoRows() {
        assertTrue(SkillRows.build(null).isEmpty());
        ProgressSkills none = new ProgressSkills();
        none.grammar = skill(null, null, null);
        none.vocabulary = skill(null, null, null);
        assertTrue(SkillRows.build(none).isEmpty());
    }

    @Test
    public void fourRowsInOrderWithScoreAndChange() {
        ProgressSkills s = new ProgressSkills();
        s.grammar = skill(74, 70, 4);
        s.vocabulary = skill(60, 66, -6);
        s.fluency = skill(80, 80, 0);
        s.pronunciation = skill(55, null, null);
        List<SkillRows.Row> rows = SkillRows.build(s);
        assertEquals(4, rows.size());
        assertEquals(SkillRows.Kind.GRAMMAR, rows.get(0).kind);
        assertEquals(SkillRows.Kind.VOCABULARY, rows.get(1).kind);
        assertEquals(SkillRows.Kind.FLUENCY, rows.get(2).kind);
        assertEquals(SkillRows.Kind.PRONUNCIATION, rows.get(3).kind);

        assertEquals(Integer.valueOf(74), rows.get(0).score);
        assertEquals(SkillRows.Direction.UP, rows.get(0).direction());
        assertEquals("\u25B2 +4", rows.get(0).changeLabel());

        assertEquals(SkillRows.Direction.DOWN, rows.get(1).direction());
        assertEquals("\u25BC -6", rows.get(1).changeLabel());

        assertEquals(SkillRows.Direction.FLAT, rows.get(2).direction());
        assertEquals("0", rows.get(2).changeLabel());
    }

    @Test
    public void missingChangeIsHiddenNotZero() {
        ProgressSkills s = new ProgressSkills();
        s.grammar = skill(55, null, null);
        SkillRows.Row row = SkillRows.build(s).get(0);
        assertEquals(Integer.valueOf(55), row.score);
        assertNull(row.change);
        assertEquals(SkillRows.Direction.NONE, row.direction());
        assertEquals("", row.changeLabel());
    }

    @Test
    public void nullSkillObjectsBecomeEmptyRowsWhileOthersHaveData() {
        ProgressSkills s = new ProgressSkills();
        s.grammar = skill(70, 65, 5);
        // vocabulary, fluency, pronunciation là null (server cũ hoặc app chưa gửi độ tin cậy)
        List<SkillRows.Row> rows = SkillRows.build(s);
        assertEquals(4, rows.size());
        assertNull(rows.get(3).score);
        assertEquals(SkillRows.Direction.NONE, rows.get(3).direction());
    }

    @Test
    public void lastWeekOnlyStillShowsRows() {
        ProgressSkills s = new ProgressSkills();
        s.grammar = skill(null, 70, null);       // tuần này chưa luyện: có hàng nhưng không có điểm
        List<SkillRows.Row> rows = SkillRows.build(s);
        assertEquals(4, rows.size());
        assertNull(rows.get(0).score);
        assertEquals(Integer.valueOf(70), rows.get(0).previous);
        assertEquals(SkillRows.Direction.NONE, rows.get(0).direction());
    }
}

package com.example.pairup.history;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.pairup.network.ApiModels.AiSession;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class AiHistoryRowsTest {

    private static final ZoneId UTC = ZoneId.of("UTC");
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 18);

    private static AiSession session(String id, String startedAt, int seconds, int turns) {
        AiSession s = new AiSession();
        s.id = id;
        s.startedAt = startedAt;
        s.speakingSeconds = seconds;
        s.turnCount = turns;
        return s;
    }

    @Test
    public void groupsByDayWithHeaders() {
        List<AiSession> items = Arrays.asList(
                session("a", "2026-11-18T10:00:00Z", 60, 2),
                session("b", "2026-11-18T08:00:00Z", 60, 2),
                session("c", "2026-11-17T20:00:00Z", 60, 2),
                session("d", "2026-11-10T20:00:00Z", 60, 2));
        List<AiHistoryRows.Row> rows = AiHistoryRows.build(items, UTC, TODAY);
        assertEquals(7, rows.size());
        assertTrue(rows.get(0).header);
        assertEquals(HistoryRows.Section.TODAY, rows.get(0).section);
        assertFalse(rows.get(1).header);
        assertEquals("a", rows.get(1).item.id);
        assertEquals("b", rows.get(2).item.id);
        assertTrue(rows.get(3).header);
        assertEquals(HistoryRows.Section.YESTERDAY, rows.get(3).section);
        assertTrue(rows.get(5).header);
        assertEquals(HistoryRows.Section.OLDER, rows.get(5).section);
    }

    @Test
    public void brokenStartTimeIsSkippedAndEmptyListIsEmpty() {
        assertTrue(AiHistoryRows.build(Collections.emptyList(), UTC, TODAY).isEmpty());
        List<AiHistoryRows.Row> rows = AiHistoryRows.build(Arrays.asList(session("x", "not a date", 10, 1), session("y", null, 10, 1)), UTC, TODAY);
        assertTrue(rows.isEmpty());
    }

    @Test
    public void localTimeZoneMovesTheDay() {
        // 20:00 UTC ngày 17 là 03:00 ngày 18 ở Việt Nam
        List<AiHistoryRows.Row> rows = AiHistoryRows.build(Collections.singletonList(session("a", "2026-11-17T20:00:00Z", 10, 1)),
                ZoneId.of("Asia/Ho_Chi_Minh"), TODAY);
        assertEquals(HistoryRows.Section.TODAY, rows.get(0).section);
    }

    @Test
    public void statsSumMinutesRoundedDownAndTurns() {
        AiHistoryRows.Stats s = AiHistoryRows.stats(Arrays.asList(session("a", "2026-11-18T10:00:00Z", 100, 3), session("b", "2026-11-18T11:00:00Z", 50, 2)));
        assertEquals(2, s.sessions);
        assertEquals(2, s.minutes);      // 150 giây = 2 phút (làm tròn xuống)
        assertEquals(5, s.turns);
        AiHistoryRows.Stats none = AiHistoryRows.stats(Collections.emptyList());
        assertEquals(0, none.sessions);
        assertEquals(0, none.minutes);
        assertEquals(0, none.turns);
    }

    @Test
    public void negativeNumbersDoNotReduceTheTotals() {
        AiHistoryRows.Stats s = AiHistoryRows.stats(Arrays.asList(session("a", "2026-11-18T10:00:00Z", -60, -1), session("b", "2026-11-18T11:00:00Z", 120, 4)));
        assertEquals(2, s.minutes);
        assertEquals(4, s.turns);
    }
}

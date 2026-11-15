package com.example.pairup.match;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

/** Ba cờ trình độ của server (ghép theo BẬC A, B, C) và dải trình độ hiển thị. */
public class MatchRangeTest {

    private static final MatchRange.Flags SAME = new MatchRange.Flags(true, false, false);
    private static final MatchRange.Flags ALL = new MatchRange.Flags(true, true, true);

    private static String[][] spans(String level, MatchRange.Flags flags) {
        List<String[]> list = MatchRange.levelSpans(level, flags);
        return list.toArray(new String[0][]);
    }

    @Test
    public void noneIsOnlyTrueWhenEveryFlagIsOff() {
        assertTrue(new MatchRange.Flags(false, false, false).isNone());
        assertFalse(SAME.isNone());
        assertFalse(new MatchRange.Flags(false, true, false).isNone());
        assertFalse(new MatchRange.Flags(false, false, true).isNone());
    }

    @Test
    public void sameOnlyStaysInsideOwnTier() {
        assertArrayEquals(new String[][] {{"B1", "B2"}}, spans("B1", SAME));   // ví dụ trên màn thiết kế: "từ B1 đến B2"
        assertArrayEquals(new String[][] {{"B1", "B2"}}, spans("B2", SAME));   // B1 và B2 cùng bậc B
        assertArrayEquals(new String[][] {{"A1", "A2"}}, spans("A2", SAME));
        assertArrayEquals(new String[][] {{"C1", "C2"}}, spans("C1", SAME));
    }

    @Test
    public void allFlagsCoverEveryLevel() {
        assertArrayEquals(new String[][] {{"A1", "C2"}}, spans("B1", ALL));
        assertArrayEquals(new String[][] {{"A1", "C2"}}, spans("A1", ALL));
        assertArrayEquals(new String[][] {{"A1", "C2"}}, spans("C2", ALL));
    }

    @Test
    public void lowerAndHigherAreIndependentOfEachOther() {
        assertArrayEquals(new String[][] {{"B1", "C2"}}, spans("B2", new MatchRange.Flags(true, false, true)));
        assertArrayEquals(new String[][] {{"A1", "B2"}}, spans("B1", new MatchRange.Flags(true, true, false)));
        assertArrayEquals(new String[][] {{"A1", "B2"}}, spans("C1", new MatchRange.Flags(false, true, false)));   // chỉ thấp hơn: A và B
        assertArrayEquals(new String[][] {{"C1", "C2"}}, spans("B1", new MatchRange.Flags(false, false, true)));   // chỉ cao hơn: C
        assertArrayEquals(new String[][] {{"A1", "A2"}}, spans("B1", new MatchRange.Flags(false, true, false)));   // chỉ thấp hơn: A
    }

    @Test
    public void tiersThatAreNotAdjacentGiveTwoSpans() {
        // bỏ cùng bậc nhưng bật cả thấp hơn và cao hơn: A và C, không có B
        assertArrayEquals(new String[][] {{"A1", "A2"}, {"C1", "C2"}}, spans("B1", new MatchRange.Flags(false, true, true)));
        assertEquals(2, MatchRange.levelSpans("B2", new MatchRange.Flags(false, true, true)).size());
    }

    @Test
    public void unknownLevelOrNoFlagGivesTheLevelItself() {
        assertArrayEquals(new String[][] {{"", ""}}, spans(null, SAME));
        assertArrayEquals(new String[][] {{"X9", "X9"}}, spans("X9", SAME));
        assertArrayEquals(new String[][] {{"B1", "B1"}}, spans("B1", new MatchRange.Flags(false, false, false)));
    }
}

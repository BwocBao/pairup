package com.example.pairup.progress;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import org.junit.Test;

public class LevelDisplayTest {

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    @Test
    public void percentIsCappedAndNeverNegative() {
        assertEquals(40, LevelDisplay.percentOf(180, 450));
        assertEquals(100, LevelDisplay.percentOf(900, 450));
        assertEquals(0, LevelDisplay.percentOf(-5, 450));
        assertEquals(100, LevelDisplay.percentOf(0, 0));
    }

    @Test
    public void showsDateOnlyWhileStillWaiting() {
        Instant now = Instant.parse("2026-11-30T00:00:00Z");
        assertEquals(LocalDate.of(2026, 12, 10), LevelDisplay.waitingUntil("2026-12-09T20:00:00Z", now, VN));
        assertNull(LevelDisplay.waitingUntil("2026-11-01T00:00:00Z", now, VN));
        assertNull(LevelDisplay.waitingUntil(null, now, VN));
        assertNull(LevelDisplay.waitingUntil("khong phai ngay", now, VN));
    }
}

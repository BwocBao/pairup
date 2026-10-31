package com.example.pairup.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.Test;

/** Đọc giờ ISO-8601 của server và đổi sang ngày theo múi giờ của máy. */
public class ChatTimesTest {

    @Test
    public void parsesServerInstant() {
        assertEquals(Instant.parse("2026-10-31T19:56:01.754374Z"), ChatTimes.parse("2026-10-31T19:56:01.754374Z"));
    }

    @Test
    public void invalidOrMissingIsNull() {
        assertNull(ChatTimes.parse(null));
        assertNull(ChatTimes.parse(""));
        assertNull(ChatTimes.parse("khong-phai-gio"));
    }

    @Test
    public void dayOfUsesDeviceZone() {
        Instant instant = Instant.parse("2026-10-31T19:30:00Z");
        assertEquals(instant.atZone(ZoneId.systemDefault()).toLocalDate(), ChatTimes.dayOf(instant));
        assertEquals(LocalDate.of(2026, 10, 31).getYear(), ChatTimes.dayOf(instant).getYear());
    }
}

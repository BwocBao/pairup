package com.example.pairup.data;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** Chuyển đổi giữa giao diện (thẻ tốc độ, giờ) và dữ liệu server cho cài đặt. */
public class SettingsSyncTest {

    @Test
    public void paceMapsToServerSpeeds() {
        assertEquals(0.75, SettingsSync.paceToSpeed(0), 0.0);
        assertEquals(1.0, SettingsSync.paceToSpeed(1), 0.0);
        assertEquals(1.25, SettingsSync.paceToSpeed(2), 0.0);
        assertEquals(1.0, SettingsSync.paceToSpeed(7), 0.0);       // giá trị lạ về bình thường
    }

    @Test
    public void speedMapsBackToCards() {
        assertEquals(0, SettingsSync.speedToPace(0.75));
        assertEquals(1, SettingsSync.speedToPace(1.0));
        assertEquals(2, SettingsSync.speedToPace(1.25));
    }

    @Test
    public void speedAndPaceRoundTrip() {
        for (int pace = 0; pace <= 2; pace++) {
            assertEquals(pace, SettingsSync.speedToPace(SettingsSync.paceToSpeed(pace)));
        }
    }

    @Test
    public void oddSpeedsPickNearestCard() {
        assertEquals(0, SettingsSync.speedToPace(0.5));
        assertEquals(2, SettingsSync.speedToPace(2.0));
        assertEquals(1, SettingsSync.speedToPace(0.99));
    }

    @Test
    public void parsesServerTimeWithOrWithoutSeconds() {
        assertArrayEquals(new int[]{20, 5}, SettingsSync.parseTime("20:05:00"));
        assertArrayEquals(new int[]{7, 30}, SettingsSync.parseTime("07:30"));
        assertArrayEquals(new int[]{0, 0}, SettingsSync.parseTime("00:00:00"));
        assertArrayEquals(new int[]{23, 59}, SettingsSync.parseTime(" 23:59:59 "));
    }

    @Test
    public void rejectsUnusableTimes() {
        assertNull(SettingsSync.parseTime(null));
        assertNull(SettingsSync.parseTime(""));
        assertNull(SettingsSync.parseTime("abc"));
        assertNull(SettingsSync.parseTime("24:00"));
        assertNull(SettingsSync.parseTime("12:60"));
        assertNull(SettingsSync.parseTime("12"));
    }

    @Test
    public void formatsTimeForServer() {
        assertEquals("20:00", SettingsSync.formatTime(20, 0));
        assertEquals("07:05", SettingsSync.formatTime(7, 5));
        assertEquals("00:00", SettingsSync.formatTime(0, 0));
    }
}

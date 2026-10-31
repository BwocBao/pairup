package com.example.pairup.core;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Tên thiết bị gửi lên server (tối đa 100 ký tự). */
public class DeviceNamesTest {

    @Test
    public void joinsManufacturerAndModel() {
        assertEquals("Xiaomi Redmi Note 13", DeviceNames.limit("Xiaomi", "Redmi Note 13"));
    }

    @Test
    public void emptyOrNullFallsBackToAndroid() {
        assertEquals("Android", DeviceNames.limit("", ""));
        assertEquals("Android", DeviceNames.limit(null, null));
        assertEquals("Android", DeviceNames.limit("  ", " "));
    }

    @Test
    public void oneSideMissingStillWorks() {
        assertEquals("Pixel 8", DeviceNames.limit(null, "Pixel 8"));
        assertEquals("Google", DeviceNames.limit("Google", null));
    }

    @Test
    public void cutsToHundredCharacters() {
        String name = DeviceNames.limit("A", "b".repeat(200));

        assertEquals(100, name.length());
    }
}

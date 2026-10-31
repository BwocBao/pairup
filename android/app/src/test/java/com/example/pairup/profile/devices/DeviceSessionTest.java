package com.example.pairup.profile.devices;

import static org.junit.Assert.assertEquals;

import com.example.pairup.network.ApiModels.Session;
import java.time.Instant;
import org.junit.Test;

/** Đổi phiên đăng nhập của server thành thẻ thiết bị trên màn hình. */
public class DeviceSessionTest {

    private static final Instant NOW = Instant.parse("2026-11-01T12:00:00Z");

    private static Session session(String familyId, String deviceName, String lastActiveAt) {
        Session s = new Session();
        s.familyId = familyId;
        s.deviceName = deviceName;
        s.lastActiveAt = lastActiveAt;
        return s;
    }

    @Test
    public void mapsNameIdAndRelativeTime() {
        DeviceSession d = DeviceSession.from(session("fam-1", "Samsung SM-A546B", "2026-11-01T10:00:00Z"), NOW);

        assertEquals("fam-1", d.id);
        assertEquals("Samsung SM-A546B", d.name);
        assertEquals("2 giờ trước", d.lastActive);
    }

    @Test
    public void blankDeviceNameGetsPlaceholder() {
        assertEquals("Thiết bị không rõ tên", DeviceSession.from(session("f", null, "2026-11-01T11:59:59Z"), NOW).name);
        assertEquals("Thiết bị không rõ tên", DeviceSession.from(session("f", "   ", "2026-11-01T11:59:59Z"), NOW).name);
    }

    @Test
    public void trimsDeviceName() {
        assertEquals("Pixel 8", DeviceSession.from(session("f", "  Pixel 8 ", "2026-11-01T11:59:59Z"), NOW).name);
    }
}

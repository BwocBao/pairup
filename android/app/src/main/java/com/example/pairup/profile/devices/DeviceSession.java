package com.example.pairup.profile.devices;

import com.example.pairup.core.RelativeTime;
import com.example.pairup.network.ApiModels.Session;
import java.time.Instant;

/**
 * Một phiên đăng nhập của tài khoản trên một thiết bị - màn Thiết bị đăng nhập (Figma 169:431).
 *
 * <p>Dữ liệu thật từ {@code GET /api/users/me/sessions}. Server chỉ biết tên thiết bị (do app gửi lúc đăng nhập) và lần hoạt động cuối,
 * không có hệ điều hành hay vị trí nên màn hình không hiện hai thông tin đó.</p>
 */
public class DeviceSession {

    /** Mã phiên trên server (familyId), dùng để đăng xuất thiết bị này. */
    public final String id;
    public final String name;
    /** Lần hoạt động cuối, ví dụ "2 giờ trước". */
    public final String lastActive;

    public DeviceSession(String id, String name, String lastActive) {
        this.id = id;
        this.name = name;
        this.lastActive = lastActive;
    }

    public static DeviceSession from(Session session, Instant now) {
        String name = session.deviceName != null && !session.deviceName.trim().isEmpty()
                ? session.deviceName.trim()
                : "Thiết bị không rõ tên";
        return new DeviceSession(session.familyId, name, RelativeTime.format(session.lastActiveAt, now));
    }

    /** Figma dùng bộ icon emojione; app hiển thị emoji giống các row trong màn Cài đặt. */
    public String getIcon() {
        return "📱";
    }
}

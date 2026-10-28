package com.example.pairup.profile.devices;

/**
 * Một phiên đăng nhập của tài khoản trên một thiết bị - màn Thiết bị đăng nhập (Figma 169:431).
 *
 * <p>Dữ liệu tạm (chưa có API danh sách thiết bị).</p>
 */
public class DeviceSession {

    /** Loại thiết bị, dùng để chọn icon hiển thị trong card. */
    public enum Kind { PHONE, LAPTOP }

    public final String id;
    public final String name;
    /** Hệ điều hành kèm vị trí, ví dụ "Android 14 - Tp.HCM". */
    public final String osAndLocation;
    /** Thời điểm hoạt động cuối, ví dụ "2 giờ trước". */
    public final String lastActive;
    public final Kind kind;

    public DeviceSession(String id, String name, String osAndLocation, String lastActive, Kind kind) {
        this.id = id;
        this.name = name;
        this.osAndLocation = osAndLocation;
        this.lastActive = lastActive;
        this.kind = kind;
    }

    /** Figma dùng bộ icon emojione; app hiển thị emoji giống các row trong màn Cài đặt. */
    public String getIcon() {
        return kind == Kind.LAPTOP ? "\uD83D\uDCBB" : "\uD83D\uDCF1";
    }
}

package com.example.pairup.profile.devices;

import android.os.Build;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Kho dữ liệu tạm cho màn Thiết bị đăng nhập (Figma 169:431).
 *
 * <p>Chưa có backend nên danh sách thiết bị khác được sinh ngẫu nhiên một lần cho mỗi
 * phiên chạy; đăng xuất chỉ xoá khỏi danh sách trong bộ nhớ. Khi có API, thay các
 * phương thức ở đây bằng lời gọi mạng là đủ (màn hình không phải sửa).</p>
 *
 * <p>Thiết bị đang dùng cố định là Xiaomi Redmi Note 13 như yêu cầu; phiên bản Android
 * lấy từ máy đang chạy.</p>
 */
public final class DeviceSessionStore {

    /** {tên thiết bị, hệ điều hành, loại} - dữ liệu giả. */
    private static final String[][] DEVICE_POOL = {
            {"Samsung A54", "Android 13", "PHONE"},
            {"iPhone 13", "iOS 17", "PHONE"},
            {"Oppo Reno 15", "Android 14", "PHONE"},
            {"Xiaomi Pad 6", "Android 14", "PHONE"},
            {"iPad Air", "iPadOS 17", "PHONE"},
            {"MacBook Air", "macOS 14", "LAPTOP"},
            {"ASUS Vivobook", "Windows 11", "LAPTOP"},
            {"Dell XPS 13", "Windows 10", "LAPTOP"},
    };

    private static final String[] LOCATIONS = {"Tp.HCM", "Hà Nội", "Đà Nẵng", "Huế", "Cần Thơ"};

    private static final String[] LAST_ACTIVE = {
            "Vừa xong", "15 phút trước", "2 giờ trước", "1 ngày trước",
            "3 ngày trước", "1 tuần trước", "5 tháng trước",
    };

    private final DeviceSession currentDevice;
    private final List<DeviceSession> otherDevices = new ArrayList<>();

    /** Khởi tạo sau các bảng dữ liệu ở trên (tránh null khi chạy static initializer). */
    private static final DeviceSessionStore INSTANCE = new DeviceSessionStore();

    public static DeviceSessionStore get() {
        return INSTANCE;
    }

    private DeviceSessionStore() {
        currentDevice = new DeviceSession(
                "current",
                "Xiaomi Redmi Note 13",
                "Android " + Build.VERSION.RELEASE + " - Tp.HCM",
                "",
                DeviceSession.Kind.PHONE);

        Random random = new Random();
        List<String[]> pool = new ArrayList<>(Arrays.asList(DEVICE_POOL));
        Collections.shuffle(pool, random);

        int count = 3 + random.nextInt(2); // 3-4 thiết bị khác
        for (int i = 0; i < count && i < pool.size(); i++) {
            String[] device = pool.get(i);
            otherDevices.add(new DeviceSession(
                    "device-" + i,
                    device[0],
                    device[1] + " - " + LOCATIONS[random.nextInt(LOCATIONS.length)],
                    LAST_ACTIVE[random.nextInt(LAST_ACTIVE.length)],
                    DeviceSession.Kind.valueOf(device[2])));
        }
    }

    public DeviceSession getCurrentDevice() {
        return currentDevice;
    }

    /** Danh sách thiết bị khác đang đăng nhập (chỉ đọc). */
    public List<DeviceSession> getOtherDevices() {
        return Collections.unmodifiableList(otherDevices);
    }

    public boolean hasOtherDevices() {
        return !otherDevices.isEmpty();
    }

    /** TODO: gọi API đăng xuất khỏi một thiết bị khi có backend. */
    public void logout(String deviceId) {
        Iterator<DeviceSession> iterator = otherDevices.iterator();
        while (iterator.hasNext()) {
            if (iterator.next().id.equals(deviceId)) {
                iterator.remove();
                return;
            }
        }
    }

    /** TODO: gọi API đăng xuất khỏi tất cả thiết bị khi có backend. */
    public void logoutAll() {
        otherDevices.clear();
    }
}

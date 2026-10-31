package com.example.pairup.core;

import android.os.Build;

/**
 * Tên thiết bị gửi kèm khi đăng nhập / xác nhận email / đổi mật khẩu. Server lưu tên này để màn "Thiết bị đăng nhập"
 * hiển thị (ví dụ "Xiaomi Redmi Note 13"); tối đa 100 ký tự.
 */
public final class DeviceNames {

    private static final int MAX_LENGTH = 100;

    private DeviceNames() {
    }

    /** Hãng và kiểu máy đang chạy, hoặc "Android" nếu hệ thống không cho biết. */
    public static String current() {
        return limit(Build.MANUFACTURER, Build.MODEL);
    }

    /** Ghép hãng và kiểu máy, bỏ khoảng trắng thừa, cắt còn tối đa 100 ký tự. Tách riêng để test được trên JVM. */
    static String limit(String manufacturer, String model) {
        String name = ((manufacturer == null ? "" : manufacturer) + " " + (model == null ? "" : model)).trim();
        if (name.isEmpty()) {
            name = "Android";
        }
        return name.length() > MAX_LENGTH ? name.substring(0, MAX_LENGTH) : name;
    }
}

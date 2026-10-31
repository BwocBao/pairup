package com.example.pairup.core;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Bản sao CÀI ĐẶT của người dùng trên máy (Cài đặt, Gia sư AI...), để các màn đọc nhanh và vẫn dùng được khi mất mạng.
 * Nguồn đúng là server: {@link com.example.pairup.data.SettingsSync} kéo từ server về và đẩy thay đổi lên.
 *
 * <p>Dùng chung ở nhiều chức năng nên nằm trong {@code core/}, không thuộc riêng {@code profile/}.
 * Tên khóa ở đây là NGUỒN DUY NHẤT: màn hình và SettingsSync đều dùng các hằng số này, đừng viết chuỗi khóa ở nơi khác.</p>
 */
public final class SettingsPrefs {

    /** Tên file SharedPreferences dùng chung cho các màn Cài đặt. */
    public static final String NAME = "pairup_settings";

    // Nhắc luyện tập
    public static final String KEY_REMINDER_ENABLED = "reminder_enabled";
    public static final String KEY_REMINDER_HOUR = "reminder_hour";
    public static final String KEY_REMINDER_MINUTE = "reminder_minute";
    /** Mặt nạ bit: bit0 = Thứ 2 ... bit6 = Chủ nhật. */
    public static final String KEY_REMINDER_DAYS = "reminder_days";

    // Giọng gia sư AI
    /** 0 chậm, 1 bình thường, 2 nhanh (tương ứng 0.75, 1.0, 1.25 ở server). */
    public static final String KEY_VOICE_PACE = "voice_pace";
    public static final String KEY_VOICE_SUBTITLE = "voice_subtitle";
    public static final String KEY_VOICE_TRANSLATION = "voice_translation";

    // Quyền riêng tư
    public static final String KEY_PRIVACY_ONLINE = "privacy_online";
    public static final String KEY_PRIVACY_INVITE = "privacy_invite";
    public static final String KEY_PRIVACY_MEMORY = "privacy_memory";

    // Thông báo
    public static final String KEY_PUSH_ENABLED = "push_enabled";

    private SettingsPrefs() {
    }

    public static SharedPreferences get(Context context) {
        return context.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }
}

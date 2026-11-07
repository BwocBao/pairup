package com.example.pairup.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.pairup.core.SettingsPrefs;
import com.example.pairup.core.reminder.ReminderScheduler;
import com.example.pairup.network.ApiModels.Settings;
import com.example.pairup.network.ApiModels.UpdateSettingsRequest;

/**
 * Đồng bộ CÀI ĐẶT (nhắc luyện tập, giọng gia sư AI, quyền riêng tư) giữa máy này và server.
 *
 * <p>Server là nguồn đúng, {@link SettingsPrefs} là bản sao trên máy để các màn Cài đặt đọc nhanh và dùng được khi mất mạng:</p>
 * <ul>
 *   <li>{@link #pull()}: kéo từ server về, ghi đè bản trên máy. Gọi khi mở app và khi mở màn Cài đặt (để thấy thay đổi từ máy khác).
 *       Lỗi mạng thì giữ nguyên giá trị đang có trên máy.</li>
 *   <li>{@link #push}: gửi thay đổi lên (chỉ các trường đã đổi). Thành công thì ghi lại giá trị server trả về vào máy; lỗi thì
 *       KHÔNG đổi gì trên máy, để màn hình hoàn lại công tắc và báo người dùng.</li>
 * </ul>
 */
public final class SettingsSync {

    private final Context appContext;
    private final SharedPreferences prefs;
    private final ProfileRepository repository;

    public SettingsSync(Context context, ProfileRepository repository) {
        this.appContext = context.getApplicationContext();
        this.prefs = SettingsPrefs.get(appContext);
        this.repository = repository;
    }

    /** Kéo cài đặt từ server về máy. Không báo lỗi (lỗi mạng không làm phiền người dùng, lần mở sau sẽ thử lại). */
    public void pull() {
        repository.settings(new AuthRepository.Callback<Settings>() {
            @Override
            public void onSuccess(Settings data) {
                apply(prefs, data);
                ReminderScheduler.rescheduleAll(appContext);     // giờ nhắc có thể đã đổi từ máy khác
            }

            @Override
            public void onError(String message) {
                // giữ giá trị đang có trên máy
            }
        });
    }

    /** Gửi các trường đã đổi lên server (trường null không gửi thì giữ nguyên). Thành công thì {@code callback.onSuccess} nhận cài đặt mới. */
    public void push(UpdateSettingsRequest request, AuthRepository.Callback<Settings> callback) {
        repository.updateSettings(request, new AuthRepository.Callback<Settings>() {
            @Override
            public void onSuccess(Settings data) {
                apply(prefs, data);
                ReminderScheduler.rescheduleAll(appContext);     // bật, tắt, đổi giờ hay đổi ngày nhắc thì đặt lại báo thức ngay
                callback.onSuccess(data);
            }

            @Override
            public void onError(String message) {
                callback.onError(message);
            }
        });
    }

    /** Ghi cài đặt của server vào bản trên máy. Giờ nhắc chưa đặt (null) thì giữ giờ mặc định đang có. */
    static void apply(SharedPreferences prefs, Settings s) {
        SharedPreferences.Editor editor = prefs.edit()
                .putBoolean(SettingsPrefs.KEY_REMINDER_ENABLED, s.reminderEnabled)
                .putInt(SettingsPrefs.KEY_REMINDER_DAYS, s.reminderDays)
                .putInt(SettingsPrefs.KEY_VOICE_PACE, speedToPace(s.aiSpeed))
                .putBoolean(SettingsPrefs.KEY_VOICE_SUBTITLE, s.aiShowSubtitle)
                .putBoolean(SettingsPrefs.KEY_VOICE_TRANSLATION, s.aiShowTranslation)
                .putBoolean(SettingsPrefs.KEY_PRIVACY_ONLINE, s.showOnline)
                .putBoolean(SettingsPrefs.KEY_PRIVACY_INVITE, s.allowInvites)
                .putBoolean(SettingsPrefs.KEY_PRIVACY_MEMORY, s.aiMemoryEnabled)
                .putBoolean(SettingsPrefs.KEY_PUSH_ENABLED, s.pushEnabled);
        int[] time = parseTime(s.reminderTime);
        if (time != null) {
            editor.putInt(SettingsPrefs.KEY_REMINDER_HOUR, time[0]).putInt(SettingsPrefs.KEY_REMINDER_MINUTE, time[1]);
        }
        editor.apply();
    }

    // ------------------------------------------------------------------ phần chuyển đổi thuần (kiểm thử được trên JVM)

    /** Ba thẻ tốc độ của màn Giọng gia sư AI (0 chậm, 1 bình thường, 2 nhanh) -> tốc độ server nhận (chỉ 0.75, 1.0, 1.25). */
    public static double paceToSpeed(int pace) {
        switch (pace) {
            case 0:
                return 0.75;
            case 2:
                return 1.25;
            default:
                return 1.0;
        }
    }

    /** Tốc độ server trả -> thẻ trên màn hình; giá trị lạ thì lấy thẻ gần nhất (mặc định bình thường). */
    public static int speedToPace(double speed) {
        if (speed <= 0.875) {
            return 0;
        }
        if (speed >= 1.125) {
            return 2;
        }
        return 1;
    }

    /** "20:05" thành {20, 5}; server trả "20:05:00" cũng đọc được. Rỗng hoặc sai khuôn dạng thì null. */
    public static int[] parseTime(String time) {
        if (time == null) {
            return null;
        }
        String[] parts = time.trim().split(":");
        if (parts.length < 2) {
            return null;
        }
        try {
            int hour = Integer.parseInt(parts[0]);
            int minute = Integer.parseInt(parts[1]);
            if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
                return null;
            }
            return new int[]{hour, minute};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Giờ gửi lên server: "HH:mm". */
    public static String formatTime(int hour, int minute) {
        return String.format(java.util.Locale.ROOT, "%02d:%02d", hour, minute);
    }
}

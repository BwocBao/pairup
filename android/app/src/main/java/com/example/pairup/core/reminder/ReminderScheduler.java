package com.example.pairup.core.reminder;

import android.app.AlarmManager;
import android.app.Application;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.core.NotificationPermission;
import com.example.pairup.core.SettingsPrefs;
import com.example.pairup.network.ApiClient;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Đặt BÁO THỨC trên máy cho hai loại nhắc (không cần server):
 * <ul>
 *   <li><b>Nhắc luyện tập hàng ngày</b> (Cài đặt): đúng giờ, đúng các thứ đã chọn, theo {@link SettingsPrefs} (bản sao của cài đặt trên server).
 *       Mỗi lần nổ xong thì tự đặt lần kế tiếp.</li>
 *   <li><b>Hẹn lịch luyện</b> (trong đoạn chat): một lần, trước giờ hẹn 10 phút nếu người dùng bật "Nhắc tôi trước 10 phút". Chỉ nhắc trên máy này,
 *       người kia không nhận được gì (server không có API hẹn lịch).</li>
 * </ul>
 *
 * <p>Báo thức chính xác (xem {@link #setAlarm}) để nhắc nổ đúng giờ. Báo thức mất khi khởi động lại máy hoặc cập nhật app, nên {@link ReminderReceiver} đặt lại từ {@code SettingsPrefs} và danh sách lịch hẹn đã lưu.
 * Chưa đăng nhập thì không đặt gì; đăng xuất thì hủy hết ({@link #onLoggedOut()}).</p>
 */
public final class ReminderScheduler {

    static final String ACTION_DAILY = "com.example.pairup.action.REMINDER_DAILY";
    static final String ACTION_APPOINTMENT = "com.example.pairup.action.REMINDER_APPOINTMENT";
    static final String EXTRA_APPOINTMENT_MILLIS = "appointment_millis";
    static final String EXTRA_PEER_NAME = "peer_name";

    private static final String TAG = "ReminderScheduler";
    private static final String PREFS = "pairup_reminders";
    private static final String KEY_APPOINTMENTS = "appointments";

    private static volatile Context appContext;

    private ReminderScheduler() {
    }

    /** Gọi một lần ở {@code Application.onCreate}, SAU {@code ApiClient.init}. */
    public static void init(@NonNull Application app) {
        appContext = app;
    }

    /** Đăng xuất: hủy mọi nhắc và xóa lịch hẹn đã lưu (máy này không còn thuộc về người dùng đó). */
    public static void onLoggedOut() {
        Context context = appContext;
        if (context != null) {
            cancelAll(context);
        }
    }

    /** Đặt lại TOÀN BỘ nhắc từ dữ liệu đã lưu. Gọi khi mở app, sau khi cài đặt đổi, sau khi máy khởi động lại. Gọi lặp lại vô hại. */
    public static void rescheduleAll(@NonNull Context context) {
        Context app = context.getApplicationContext();
        if (!hasSession()) {
            cancelAll(app);
            return;
        }
        scheduleDaily(app);
        long now = System.currentTimeMillis();
        List<Appointment> kept = new ArrayList<>();
        for (Appointment a : loadAppointments(app)) {
            if (a.atMillis > now) {                      // lịch đã qua thì bỏ
                kept.add(a);
                scheduleAppointmentAlarm(app, a, now);
            }
        }
        saveAppointments(app, kept);
    }

    /** Đặt nhắc hàng ngày theo cài đặt (hoặc hủy nếu đã tắt / không chọn ngày nào). */
    static void scheduleDaily(@NonNull Context context) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        PendingIntent pending = dailyIntent(context);
        SharedPreferences prefs = SettingsPrefs.get(context);
        long next = -1;
        if (prefs.getBoolean(SettingsPrefs.KEY_REMINDER_ENABLED, false)) {
            next = ReminderPlan.nextDailyMillis(System.currentTimeMillis(), ZoneId.systemDefault(),
                    prefs.getInt(SettingsPrefs.KEY_REMINDER_HOUR, 20), prefs.getInt(SettingsPrefs.KEY_REMINDER_MINUTE, 0),
                    prefs.getInt(SettingsPrefs.KEY_REMINDER_DAYS, ReminderPlan.ALL_DAYS));
        }
        if (next < 0) {
            alarms.cancel(pending);
            return;
        }
        setAlarm(alarms, next, pending);
    }

    /**
     * Đặt báo thức đúng giờ. {@code setAndAllowWhileIdle} (không chính xác) bị lệch tới 1 giờ với báo thức ở xa, nên nhắc 20:00 có thể nổ lúc 21:00;
     * dùng báo thức chính xác (quyền USE_EXACT_ALARM / SCHEDULE_EXACT_ALARM khai báo trong manifest). Nếu người dùng đã thu hồi quyền thì dùng cửa sổ
     * 10 phút (cửa sổ ngắn hơn bị hệ thống coi là chính xác và từ chối).
     */
    private static void setAlarm(@NonNull AlarmManager alarms, long triggerMillis, @NonNull PendingIntent pending) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pending);
        } else {
            alarms.setWindow(AlarmManager.RTC_WAKEUP, triggerMillis, 10 * 60_000L, pending);
        }
    }

    /**
     * Lưu và đặt nhắc cho một lịch hẹn lúc {@code appointmentMillis}. Trả false (không đặt gì) nếu tắt nhắc trước giờ hẹn hoặc giờ hẹn đã qua.
     * Có nhiều lịch hẹn cùng lúc được; hẹn trùng đúng một thời điểm thì lịch sau thay lịch trước.
     */
    public static boolean addAppointment(@NonNull Context context, long appointmentMillis, @NonNull String peerName, boolean remindBefore) {
        Context app = context.getApplicationContext();
        long now = System.currentTimeMillis();
        if (ReminderPlan.appointmentMillis(appointmentMillis, now, remindBefore) < 0) {
            return false;
        }
        Appointment appointment = new Appointment(appointmentMillis, peerName);
        List<Appointment> all = loadAppointments(app);
        all.removeIf(a -> a.atMillis == appointmentMillis);
        all.add(appointment);
        saveAppointments(app, all);
        scheduleAppointmentAlarm(app, appointment, now);
        return true;
    }

    /** Máy này đã đặt nhắc cho lịch hẹn lúc {@code appointmentMillis} chưa (để thẻ lịch hẹn của người nhận hiện "Đã bật nhắc"). */
    public static boolean hasAppointment(@NonNull Context context, long appointmentMillis) {
        for (Appointment a : loadAppointments(context.getApplicationContext())) {
            if (a.atMillis == appointmentMillis) {
                return true;
            }
        }
        return false;
    }

    /**
     * Hủy một lịch hẹn (nút "Hủy" trên thẻ lịch hẹn trong đoạn chat): bỏ báo thức đã đặt,
     * xóa khỏi danh sách đã lưu và gỡ thông báo nếu lịch đang đổ chuông.
     */
    public static void cancelAppointment(@NonNull Context context, long appointmentMillis) {
        Context app = context.getApplicationContext();
        List<Appointment> all = loadAppointments(app);
        Appointment removed = null;
        for (Appointment a : all) {
            if (a.atMillis == appointmentMillis) {
                removed = a;
                break;
            }
        }
        if (removed != null) {
            AlarmManager alarms = app.getSystemService(AlarmManager.class);
            alarms.cancel(appointmentIntent(app, removed));
            all.remove(removed);
            saveAppointments(app, all);
        }
        ReminderReceiver.cancelAppointmentNotification(app, appointmentMillis);
    }

    /** Lịch hẹn đã nhắc xong: bỏ khỏi danh sách đã lưu. */
    static void onAppointmentFired(@NonNull Context context, long appointmentMillis) {
        Context app = context.getApplicationContext();
        List<Appointment> all = loadAppointments(app);
        if (all.removeIf(a -> a.atMillis == appointmentMillis)) {
            saveAppointments(app, all);
        }
    }

    private static void cancelAll(@NonNull Context context) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        alarms.cancel(dailyIntent(context));
        for (Appointment a : loadAppointments(context)) {
            alarms.cancel(appointmentIntent(context, a));
        }
        saveAppointments(context, new ArrayList<>());
    }

    private static void scheduleAppointmentAlarm(@NonNull Context context, @NonNull Appointment appointment, long now) {
        long trigger = ReminderPlan.appointmentMillis(appointment.atMillis, now, true);
        if (trigger < 0) {
            return;
        }
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        setAlarm(alarms, trigger, appointmentIntent(context, appointment));
    }

    private static boolean hasSession() {
        try {
            return ApiClient.get().hasSession();
        } catch (RuntimeException e) {
            return false;                                  // ApiClient chưa dựng: coi như chưa đăng nhập
        }
    }

    // ------------------------------------------------------------------ PendingIntent

    private static PendingIntent dailyIntent(@NonNull Context context) {
        Intent intent = new Intent(context, ReminderReceiver.class).setAction(ACTION_DAILY);
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Mỗi lịch hẹn một PendingIntent riêng (phân biệt bằng data), để hủy hay đặt lại lịch này không đụng lịch khác. */
    private static PendingIntent appointmentIntent(@NonNull Context context, @NonNull Appointment appointment) {
        Intent intent = new Intent(context, ReminderReceiver.class)
                .setAction(ACTION_APPOINTMENT)
                .setData(Uri.parse("pairup-reminder://appointment/" + appointment.atMillis))
                .putExtra(EXTRA_APPOINTMENT_MILLIS, appointment.atMillis)
                .putExtra(EXTRA_PEER_NAME, appointment.peerName);
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    // ------------------------------------------------------------------ lưu lịch hẹn

    private static final class Appointment {
        final long atMillis;
        final String peerName;

        Appointment(long atMillis, String peerName) {
            this.atMillis = atMillis;
            this.peerName = peerName;
        }
    }

    /**
     * Đọc danh sách lịch hẹn đã lưu (mảng JSON trong SharedPreferences riêng của app). Phải lưu lại vì khi máy khởi động lại hệ điều hành XÓA hết báo thức;
     * {@link #rescheduleAll} đọc danh sách này để đặt lại. Dữ liệu hỏng thì coi như rỗng (mất lịch cũ còn hơn làm app lỗi).
     */
    @NonNull
    private static List<Appointment> loadAppointments(@NonNull Context context) {
        List<Appointment> out = new ArrayList<>();
        String json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_APPOINTMENTS, null);
        if (json == null) {
            return out;
        }
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.getJSONObject(i);
                out.add(new Appointment(o.getLong("at"), o.optString("name", "")));
            }
        } catch (JSONException e) {
            Log.w(TAG, "danh sách lịch hẹn hỏng, bỏ qua", e);
            out.clear();
        }
        return out;
    }

    /** Ghi lại danh sách lịch hẹn dưới dạng mảng JSON (xem {@link #loadAppointments}). Không ghi được thì giữ nguyên bản cũ. */
    private static void saveAppointments(@NonNull Context context, @NonNull List<Appointment> appointments) {
        JSONArray array = new JSONArray();
        try {
            for (Appointment a : appointments) {
                array.put(new JSONObject().put("at", a.atMillis).put("name", a.peerName));
            }
        } catch (JSONException e) {
            Log.w(TAG, "không lưu được lịch hẹn", e);
            return;
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_APPOINTMENTS, array.toString()).apply();
    }

    /** Có hiện được thông báo không (xem {@link NotificationPermission}: Android 13 trở lên theo lựa chọn của người dùng, bản cũ hơn luôn được). */
    public static boolean canNotify(@NonNull Context context) {
        return NotificationPermission.isGranted(context);
    }

    /** Dùng cho {@link ReminderReceiver}: lấy tên người đã lưu kèm intent (có thể rỗng). */
    @Nullable
    static String peerNameOf(@NonNull Intent intent) {
        return intent.getStringExtra(EXTRA_PEER_NAME);
    }
}

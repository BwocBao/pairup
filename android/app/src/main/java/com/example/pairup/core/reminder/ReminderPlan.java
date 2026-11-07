package com.example.pairup.core.reminder;

import androidx.annotation.NonNull;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Tính MỐC GIỜ cho các nhắc trên máy. Lớp thuần (không dùng Android) để kiểm thử trên JVM; {@link ReminderScheduler} chỉ đặt báo thức theo các mốc này.
 */
public final class ReminderPlan {

    /** Mặt nạ cả 7 ngày: bit0 = Thứ 2 ... bit6 = Chủ nhật (cùng quy ước với {@code SettingsPrefs.KEY_REMINDER_DAYS} và server). */
    public static final int ALL_DAYS = 0x7F;
    /** Hẹn lịch: nhắc trước giờ hẹn chừng này phút (khớp dòng "Nhắc tôi trước 10 phút" trên màn Hẹn lịch). */
    public static final int APPOINTMENT_LEAD_MINUTES = 10;
    /** Nếu mốc "trước 10 phút" đã qua mà giờ hẹn chưa tới thì nhắc ngay sau chừng này mili giây. */
    static final long IMMEDIATE_DELAY_MS = 1_000L;

    private ReminderPlan() {
    }

    /**
     * Mốc nhắc hàng ngày KẾ TIẾP, sau {@code fromMillis} (đúng bằng thì tính là đã qua, để nhắc vừa nổ không đặt lại chính nó). Chỉ xét các thứ được chọn trong
     * {@code dayMask}. Trả -1 nếu không chọn ngày nào.
     */
    public static long nextDailyMillis(long fromMillis, @NonNull ZoneId zone, int hour, int minute, int dayMask) {
        LocalDate today = Instant.ofEpochMilli(fromMillis).atZone(zone).toLocalDate();
        for (int add = 0; add <= 7; add++) {            // trong 8 ngày liền chắc chắn gặp một thứ được chọn (nếu có)
            LocalDate day = today.plusDays(add);
            int bit = 1 << (day.getDayOfWeek().getValue() - 1);     // Thứ 2 = 1 -> bit0
            if ((dayMask & bit) == 0) {
                continue;
            }
            long at = day.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli();
            if (at > fromMillis) {
                return at;
            }
        }
        return -1;
    }

    /**
     * Mốc nhắc cho một lịch hẹn lúc {@code appointmentMillis}. Trả -1 (không nhắc) nếu người dùng tắt "Nhắc tôi trước 10 phút" hoặc giờ hẹn đã qua.
     * Nếu mốc trước 10 phút đã qua mà giờ hẹn chưa tới (hẹn sát giờ) thì nhắc gần như ngay.
     */
    public static long appointmentMillis(long appointmentMillis, long nowMillis, boolean remindBefore) {
        if (!remindBefore || appointmentMillis <= nowMillis) {
            return -1;
        }
        long lead = appointmentMillis - APPOINTMENT_LEAD_MINUTES * 60_000L;
        return Math.max(lead, nowMillis + IMMEDIATE_DELAY_MS);
    }

    /** Còn bao nhiêu phút nữa tới giờ hẹn (làm tròn LÊN để "còn 0 phút" không xuất hiện khi chưa tới giờ; đã qua thì 0). */
    public static int minutesLeft(long appointmentMillis, long nowMillis) {
        long ms = appointmentMillis - nowMillis;
        return ms <= 0 ? 0 : (int) ((ms + 59_999L) / 60_000L);
    }
}

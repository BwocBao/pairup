package com.example.pairup.chat;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.R;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Locale;

/**
 * Mã hóa / giải mã thẻ lịch hẹn nằm trong nội dung tin nhắn.
 *
 * <p>Server hiện chỉ lưu tin chữ nên lịch hẹn được gửi như một tin chữ có tiền tố riêng.
 * App đọc tiền tố này để vẽ thẻ lịch hẹn ({@code item_chat_appointment}) thay cho bong bóng
 * chữ; người nhận cũng thấy thẻ nhờ cùng định dạng. Nội dung vẫn nằm trong giới hạn
 * 1000 ký tự của server.</p>
 */
public final class ChatAppointment {

    /** Tin đặt lịch: {@code [[pairup:appointment:v1]]<millis>}. */
    static final String PREFIX_BOOKED = "[[pairup:appointment:v1]]";
    /** Tin hủy lịch: {@code [[pairup:appointment-cancel:v1]]<millis>}. */
    static final String PREFIX_CANCELLED = "[[pairup:appointment-cancel:v1]]";

    private ChatAppointment() {
    }

    @NonNull
    public static String encode(long atMillis) {
        return PREFIX_BOOKED + atMillis;
    }

    @NonNull
    public static String encodeCancelled(long atMillis) {
        return PREFIX_CANCELLED + atMillis;
    }

    /** Đọc nội dung tin; null nếu đây không phải tin lịch hẹn. */
    @Nullable
    public static Appointment parse(@Nullable String content) {
        if (content == null) {
            return null;
        }
        boolean cancelled;
        String raw;
        if (content.startsWith(PREFIX_CANCELLED)) {
            cancelled = true;
            raw = content.substring(PREFIX_CANCELLED.length());
        } else if (content.startsWith(PREFIX_BOOKED)) {
            cancelled = false;
            raw = content.substring(PREFIX_BOOKED.length());
        } else {
            return null;
        }
        try {
            long atMillis = Long.parseLong(raw.trim());
            return atMillis > 0 ? new Appointment(atMillis, cancelled) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Thẻ lịch hẹn có hiện nút "Nhắc tôi" không: chỉ thẻ do NGƯỜI KIA gửi (thẻ của mình đã đặt nhắc lúc hẹn), chưa bị hủy, và giờ hẹn còn ở phía trước.
     */
    public static boolean canRemind(boolean mine, boolean cancelled, long atMillis, long nowMillis) {
        return !mine && !cancelled && atMillis > nowMillis;
    }

    /**
     * Người kia vừa hủy lịch hẹn lúc {@code atMillis} (tin hủy không phải của mình) mà máy này đã đặt nhắc cho lịch đó thì phải gỡ nhắc, không thì tới giờ
     * máy vẫn đổ chuông cho một buổi đã hủy. Tin hủy do chính mình gửi đã được gỡ nhắc lúc bấm "Hủy" nên không tính ở đây.
     */
    public static boolean shouldDropReminder(boolean mine, boolean cancelled, long atMillis, boolean reminderSet) {
        return !mine && cancelled && atMillis > 0 && reminderSet;
    }

    /** Đoạn xem trước cho danh sách cuộc trò chuyện / thông báo đẩy. */
    @NonNull
    public static String preview(@NonNull Context context, @NonNull Appointment appointment) {
        return context.getString(appointment.cancelled
                ? R.string.chat_preview_appointment_cancelled
                : R.string.chat_preview_appointment);
    }

    @NonNull
    static String weekday(@NonNull Context context, long atMillis) {
        switch (at(atMillis).getDayOfWeek()) {
            case MONDAY:
                return context.getString(R.string.day_mon);
            case TUESDAY:
                return context.getString(R.string.day_tue);
            case WEDNESDAY:
                return context.getString(R.string.day_wed);
            case THURSDAY:
                return context.getString(R.string.day_thu);
            case FRIDAY:
                return context.getString(R.string.day_fri);
            case SATURDAY:
                return context.getString(R.string.day_sat);
            default:
                return context.getString(R.string.day_sun);
        }
    }

    @NonNull
    static String dayOfMonth(long atMillis) {
        return String.valueOf(at(atMillis).getDayOfMonth());
    }

    @NonNull
    static String month(@NonNull Context context, long atMillis) {
        return context.getString(R.string.chat_appointment_month_format, at(atMillis).getMonthValue());
    }

    @NonNull
    static String time(@NonNull Context context, long atMillis) {
        ZonedDateTime dateTime = at(atMillis);
        return context.getString(R.string.chat_appointment_time_format,
                String.format(Locale.getDefault(), "%02d : %02d",
                        dateTime.getHour(), dateTime.getMinute()));
    }

    @NonNull
    private static ZonedDateTime at(long atMillis) {
        return Instant.ofEpochMilli(atMillis).atZone(ZoneId.systemDefault());
    }

    /** Một thẻ lịch hẹn đã giải mã. */
    public static final class Appointment {
        public final long atMillis;
        public final boolean cancelled;

        Appointment(long atMillis, boolean cancelled) {
            this.atMillis = atMillis;
            this.cancelled = cancelled;
        }
    }
}

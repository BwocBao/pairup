package com.example.pairup.chat;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.example.pairup.R;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/** Định dạng giờ cho màn chat. Server trả giờ UTC dạng ISO-8601; ở đây đổi sang múi giờ của máy. */
final class ChatTimes {

    private static final DateTimeFormatter HOUR_MINUTE = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DAY_MONTH = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter FULL_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private ChatTimes() {
    }

    /** Đọc giờ ISO-8601 của server; chuỗi null hoặc hỏng thì null. */
    @Nullable
    static Instant parse(@Nullable String iso) {
        if (iso == null) {
            return null;
        }
        try {
            return Instant.parse(iso);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** Giờ hiện bên phải mỗi dòng danh sách: hôm nay "20:15", hôm qua "Hôm qua", cũ hơn "05/10". */
    @NonNull
    static String listTime(@NonNull Context context, @Nullable String iso) {
        Instant instant = parse(iso);
        if (instant == null) {
            return "";
        }
        LocalDate day = instant.atZone(ZoneId.systemDefault()).toLocalDate();
        LocalDate today = LocalDate.now();
        if (day.equals(today)) {
            return instant.atZone(ZoneId.systemDefault()).format(HOUR_MINUTE);
        }
        if (day.equals(today.minusDays(1))) {
            return context.getString(R.string.chat_time_yesterday);
        }
        return day.format(DAY_MONTH);
    }

    /** Nhãn ngày chen giữa các tin: "Hôm nay", "Hôm qua" hoặc "05/10/2026". */
    @NonNull
    static String dayLabel(@NonNull Context context, @NonNull LocalDate day) {
        LocalDate today = LocalDate.now();
        if (day.equals(today)) {
            return context.getString(R.string.chat_thread_today);
        }
        if (day.equals(today.minusDays(1))) {
            return context.getString(R.string.chat_time_yesterday);
        }
        return day.format(FULL_DATE);
    }

    @NonNull
    static LocalDate dayOf(@NonNull Instant instant) {
        return instant.atZone(ZoneId.systemDefault()).toLocalDate();
    }
}

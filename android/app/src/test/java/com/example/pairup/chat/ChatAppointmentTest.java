package com.example.pairup.chat;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Quy tắc nút "Nhắc tôi" trên thẻ lịch hẹn của người nhận, và gỡ nhắc khi người kia hủy lịch. */
public class ChatAppointmentTest {

    private static final long NOW = 1_700_000_000_000L;
    private static final long HOUR = 3_600_000L;

    @Test
    public void remindButtonShowsOnlyOnThePeersFutureUncancelledCard() {
        assertTrue(ChatAppointment.canRemind(false, false, NOW + HOUR, NOW));
        assertFalse("thẻ của mình đã có chuông từ lúc đặt lịch", ChatAppointment.canRemind(true, false, NOW + HOUR, NOW));
        assertFalse("lịch đã hủy", ChatAppointment.canRemind(false, true, NOW + HOUR, NOW));
        assertFalse("giờ hẹn đã qua", ChatAppointment.canRemind(false, false, NOW - 1, NOW));
        assertFalse("đúng giờ hẹn cũng coi là đã qua", ChatAppointment.canRemind(false, false, NOW, NOW));
    }

    @Test
    public void aReminderIsDroppedOnlyWhenThePeerCancelsAnAppointmentWeSetOneFor() {
        assertTrue(ChatAppointment.shouldDropReminder(false, true, NOW + HOUR, true));
        assertFalse("chưa đặt nhắc thì không có gì để gỡ", ChatAppointment.shouldDropReminder(false, true, NOW + HOUR, false));
        assertFalse("tin hủy do chính mình gửi: đã gỡ lúc bấm Hủy", ChatAppointment.shouldDropReminder(true, true, NOW + HOUR, true));
        assertFalse("thẻ đặt lịch (không phải tin hủy)", ChatAppointment.shouldDropReminder(false, false, NOW + HOUR, true));
        assertFalse("không có giờ hẹn", ChatAppointment.shouldDropReminder(false, true, 0, true));
    }
}

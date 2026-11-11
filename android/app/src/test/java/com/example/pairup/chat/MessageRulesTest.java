package com.example.pairup.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Quy tắc hiện nút Sửa và Thu hồi (khớp backend: sửa trong 15 phút, chỉ tin chữ của mình; thu hồi bất kỳ lúc nào). */
public class MessageRulesTest {

    private static final long NOW = 1_700_000_000_000L;
    private static final long MIN = 60_000L;

    @Test
    public void editIsAllowedForOwnTextMessageInsideTheWindow() {
        assertTrue(MessageRules.canEdit(true, false, false, 10, false, NOW - 5 * MIN, NOW));
        assertTrue(MessageRules.canEdit(true, false, false, 10, false, NOW - 14 * MIN, NOW));
    }

    @Test
    public void editIsHiddenOnceTheWindowIsAboutToClose() {
        // 14 phút 55 giây: còn dưới chừa 10 giây an toàn nên ẩn
        assertFalse(MessageRules.canEdit(true, false, false, 10, false, NOW - (14 * MIN + 55_000), NOW));
        assertFalse(MessageRules.canEdit(true, false, false, 10, false, NOW - 16 * MIN, NOW));
        assertFalse(MessageRules.canEdit(true, false, false, 10, false, NOW - 3 * 60 * MIN, NOW));
    }

    @Test
    public void editIsNeverAllowedForOtherPeopleImagesDeletedPendingOrAppointments() {
        long recent = NOW - MIN;
        assertFalse("tin của người kia", MessageRules.canEdit(false, false, false, 10, false, recent, NOW));
        assertFalse("tin ảnh", MessageRules.canEdit(true, true, false, 10, false, recent, NOW));
        assertFalse("tin đã thu hồi", MessageRules.canEdit(true, false, true, 10, false, recent, NOW));
        assertFalse("tin chưa có mã server (đang gửi)", MessageRules.canEdit(true, false, false, 0, false, recent, NOW));
        assertFalse("thẻ lịch hẹn", MessageRules.canEdit(true, false, false, 10, true, recent, NOW));
        assertFalse("không biết giờ gửi", MessageRules.canEdit(true, false, false, 10, false, 0, NOW));
    }

    @Test
    public void deleteIsAllowedAnyTimeForOwnConfirmedMessages() {
        assertTrue(MessageRules.canDelete(true, false, 10));
        assertFalse("tin của người kia", MessageRules.canDelete(false, false, 10));
        assertFalse("đã thu hồi rồi", MessageRules.canDelete(true, true, 10));
        assertFalse("chưa có mã server", MessageRules.canDelete(true, false, 0));
    }

    @Test
    public void previewUsesReplacementTextForDeletedAndImageMessages() {
        assertEquals("DELETED", MessageRules.previewKind(true, "TEXT"));
        assertEquals("DELETED", MessageRules.previewKind(true, "IMAGE"));   // thu hồi thắng loại tin
        assertEquals("IMAGE", MessageRules.previewKind(false, "IMAGE"));
        assertNull(MessageRules.previewKind(false, "TEXT"));
        assertNull("app cũ/ tin cũ không có type", MessageRules.previewKind(false, null));
    }
}

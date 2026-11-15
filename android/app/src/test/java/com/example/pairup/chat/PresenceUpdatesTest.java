package com.example.pairup.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

/** Sự kiện PRESENCE đổi chấm xanh của đúng dòng cuộc trò chuyện, không đụng tới dòng khác và không tạo danh sách mới khi không có gì đổi. */
public class PresenceUpdatesTest {

    private static ChatConversation conv(long id, long peerId, boolean online) {
        return new ChatConversation(id, peerId, "Người " + peerId, "xin chào", "10:00", null, "N", false, online, "NONE", "FRIENDS");
    }

    @Test
    public void onlineEventTurnsTheMatchingRowOnAndLeavesOthersAlone() {
        List<ChatConversation> list = Arrays.asList(conv(1, 10, false), conv(2, 20, false));

        List<ChatConversation> updated = PresenceUpdates.apply(list, 20, true);

        assertNotSame("có dòng đổi thì phải ra danh sách mới", list, updated);
        assertFalse(updated.get(0).online);
        assertTrue(updated.get(1).online);
        assertFalse("danh sách cũ không bị sửa", list.get(1).online);
        assertSame("dòng không đổi được giữ nguyên đối tượng", list.get(0), updated.get(0));
    }

    @Test
    public void offlineEventTurnsTheRowOff() {
        List<ChatConversation> list = Collections.singletonList(conv(1, 10, true));
        assertFalse(PresenceUpdates.apply(list, 10, false).get(0).online);
    }

    @Test
    public void nothingChangesWhenStateAlreadyMatches() {
        List<ChatConversation> list = Arrays.asList(conv(1, 10, true), conv(2, 20, false));
        assertSame(list, PresenceUpdates.apply(list, 10, true));
        assertSame(list, PresenceUpdates.apply(list, 20, false));
    }

    @Test
    public void unknownUserLeavesTheListUntouched() {
        List<ChatConversation> list = Arrays.asList(conv(1, 10, false));
        assertSame(list, PresenceUpdates.apply(list, 999, true));
        assertSame(Collections.<ChatConversation>emptyList(), PresenceUpdates.apply(Collections.<ChatConversation>emptyList(), 1, true));
    }

    @Test
    public void everyRowOfTheSamePersonIsUpdated() {
        List<ChatConversation> list = Arrays.asList(conv(1, 10, false), conv(2, 10, false), conv(3, 30, false));
        List<ChatConversation> updated = PresenceUpdates.apply(list, 10, true);
        assertTrue(updated.get(0).online);
        assertTrue(updated.get(1).online);
        assertFalse(updated.get(2).online);
    }

    @Test
    public void withOnlineKeepsEverythingElse() {
        ChatConversation original = conv(5, 50, false);
        ChatConversation on = original.withOnline(true);
        assertTrue(on.online);
        assertEquals(original.id, on.id);
        assertEquals(original.peerId, on.peerId);
        assertEquals(original.name, on.name);
        assertEquals(original.preview, on.preview);
        assertEquals(original.friendStatus, on.friendStatus);
        assertSame("không đổi thì trả chính nó", original, original.withOnline(false));
    }
}

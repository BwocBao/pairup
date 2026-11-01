package com.example.pairup.push;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

/** Đọc tin FCM dữ liệu: đúng năm loại, người liên quan theo từng loại, giá trị thiếu hoặc hỏng không làm sập. */
public class PushMessageTest {

    private static Map<String, String> data(String... keyValues) {
        Map<String, String> map = new HashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            map.put(keyValues[i], keyValues[i + 1]);
        }
        return map;
    }

    @Test
    public void messageUsesSenderFields() {
        PushMessage m = PushMessage.parse(data("type", "MESSAGE", "conversationId", "12", "messageId", "99",
                "senderId", "7", "senderName", "Linh", "senderAvatar", "https://x/a.jpg", "preview", "Hello", "unreadCount", "3"));

        assertEquals(PushMessage.MESSAGE, m.type());
        assertEquals(12, m.conversationId());
        assertEquals(7, m.peerId());
        assertEquals("Linh", m.peerName());
        assertEquals("https://x/a.jpg", m.peerAvatar());
        assertEquals("Hello", m.preview());
        assertEquals(3, m.unreadCount());
    }

    @Test
    public void friendEventsUseUserFields() {
        PushMessage m = PushMessage.parse(data("type", "FRIEND_REQUEST", "conversationId", "5", "userId", "8", "userName", "Nam", "userAvatar", ""));

        assertEquals(8, m.peerId());
        assertEquals("Nam", m.peerName());
        assertNull("ảnh rỗng nghĩa là chưa có ảnh", m.peerAvatar());
        assertEquals(PushMessage.FRIEND_ACCEPTED,
                PushMessage.parse(data("type", "FRIEND_ACCEPTED", "userId", "1")).type());
    }

    @Test
    public void callUsesCallerFieldsAndExpiry() {
        PushMessage m = PushMessage.parse(data("type", "CALL_INVITE", "callId", "3f2a9c1e-4b7d-4e0f-8a1b-2c3d4e5f6a7b", "conversationId", "12",
                "callerId", "9", "callerName", "Hana", "callerAvatar", "", "expiresAt", "2026-11-01T09:31:00Z"));

        assertEquals("3f2a9c1e-4b7d-4e0f-8a1b-2c3d4e5f6a7b", m.callId());
        assertEquals(9, m.peerId());
        assertEquals("Hana", m.peerName());
        assertEquals(1793525460000L, m.expiresAtMillis());
        assertEquals("CALL_CANCEL chỉ có callId", "abc", PushMessage.parse(data("type", "CALL_CANCEL", "callId", "abc")).callId());
    }

    @Test
    public void unknownOrMissingTypeIsIgnored() {
        assertNull(PushMessage.parse(null));
        assertNull(PushMessage.parse(data()));
        assertNull(PushMessage.parse(data("type", "SOMETHING_NEW", "conversationId", "1")));
    }

    @Test
    public void missingOrBadValuesFallBackInsteadOfThrowing() {
        PushMessage m = PushMessage.parse(data("type", "MESSAGE", "conversationId", "khong-phai-so", "unreadCount", "-4", "expiresAt", "hom-qua"));

        assertEquals(0, m.conversationId());
        assertEquals(0, m.peerId());
        assertEquals("", m.peerName());
        assertEquals("", m.callId());
        assertEquals("ít nhất 1: tin vừa tới cũng là chưa đọc", 1, m.unreadCount());
        assertEquals(0, m.expiresAtMillis());
    }

    @Test
    public void unreadCountOfOneMessage() {
        assertEquals(1, PushMessage.parse(data("type", "MESSAGE")).unreadCount());
        assertEquals(1, PushMessage.parse(data("type", "MESSAGE", "unreadCount", "1")).unreadCount());
    }
}

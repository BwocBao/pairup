package com.example.pairup.network;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.pairup.network.ApiModels.DmEvent;
import com.example.pairup.network.ApiModels.Message;
import com.google.gson.Gson;
import org.junit.Test;

/**
 * Hợp đồng JSON của tin nhắn với backend (các trường theo MessageResponse trong docs/swagger.json): tin ảnh, tin đã sửa, tin đã thu hồi,
 * và hai sự kiện WebSocket MESSAGE_EDITED, MESSAGE_DELETED. Tin cũ (không có các trường mới) vẫn đọc được như tin chữ chưa sửa chưa thu hồi.
 */
public class ChatMessageJsonTest {

    private final Gson gson = new Gson();

    @Test
    public void imageMessageCarriesTypeAndUrl() {
        Message m = gson.fromJson("{\"id\":7,\"conversationId\":3,\"senderId\":2,\"content\":\"\",\"clientMsgId\":\"abc\","
                + "\"createdAt\":\"2026-11-11T08:00:00Z\",\"readAt\":null,\"type\":\"IMAGE\","
                + "\"imageUrl\":\"https://res.cloudinary.com/demo/image/upload/x.jpg\",\"editedAt\":null,\"deleted\":false}", Message.class);

        assertEquals("IMAGE", m.type);
        assertEquals("https://res.cloudinary.com/demo/image/upload/x.jpg", m.imageUrl);
        assertEquals("", m.content);
        assertNull(m.editedAt);
        assertFalse(m.deleted);
    }

    @Test
    public void editedAndDeletedFlagsAreRead() {
        Message edited = gson.fromJson("{\"id\":8,\"content\":\"Hi\",\"type\":\"TEXT\",\"editedAt\":\"2026-11-11T08:05:00Z\",\"deleted\":false}", Message.class);
        assertNotNull(edited.editedAt);
        assertFalse(edited.deleted);

        Message deleted = gson.fromJson("{\"id\":9,\"content\":\"\",\"type\":\"IMAGE\",\"imageUrl\":null,\"deleted\":true}", Message.class);
        assertTrue(deleted.deleted);
        assertNull(deleted.imageUrl);
        assertEquals("IMAGE", deleted.type);      // thu hồi vẫn giữ loại cũ: app dựa vào deleted, không dựa vào type
    }

    @Test
    public void oldMessagesWithoutNewFieldsStillParse() {
        Message m = gson.fromJson("{\"id\":1,\"conversationId\":3,\"senderId\":2,\"content\":\"hello\",\"clientMsgId\":\"c1\",\"createdAt\":\"2026-10-26T08:30:00Z\"}", Message.class);

        assertNull(m.type);
        assertNull(m.imageUrl);
        assertNull(m.editedAt);
        assertFalse(m.deleted);
        assertEquals("hello", m.content);
    }

    @Test
    public void editedAndDeletedWebSocketEventsCarryTheUpdatedMessage() {
        DmEvent edited = gson.fromJson("{\"type\":\"MESSAGE_EDITED\",\"conversationId\":3,"
                + "\"message\":{\"id\":8,\"content\":\"Hi there\",\"editedAt\":\"2026-11-11T08:05:00Z\",\"deleted\":false}}", DmEvent.class);
        assertEquals("MESSAGE_EDITED", edited.type);
        assertEquals(Long.valueOf(3), edited.conversationId);
        assertEquals("Hi there", edited.message.content);
        assertNotNull(edited.message.editedAt);

        DmEvent deleted = gson.fromJson("{\"type\":\"MESSAGE_DELETED\",\"conversationId\":3,\"message\":{\"id\":9,\"content\":\"\",\"deleted\":true}}", DmEvent.class);
        assertEquals("MESSAGE_DELETED", deleted.type);
        assertTrue(deleted.message.deleted);
        assertEquals(9L, deleted.message.id);
    }

    @Test
    public void editRequestSerializesAsContentOnly() {
        assertEquals("{\"content\":\"Hello\"}", gson.toJson(new ApiModels.EditMessageRequest("Hello")));
    }
}

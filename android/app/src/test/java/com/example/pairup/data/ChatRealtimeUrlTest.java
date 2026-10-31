package com.example.pairup.data;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Địa chỉ WebSocket suy ra từ địa chỉ REST (cùng máy chủ, đường dẫn /ws). */
public class ChatRealtimeUrlTest {

    @Test
    public void httpBecomesWs() {
        assertEquals("ws://10.0.2.2:8080/ws", ChatRealtime.webSocketUrl("http://10.0.2.2:8080/"));
    }

    @Test
    public void httpsBecomesWss() {
        assertEquals("wss://api.pairup.vn/ws", ChatRealtime.webSocketUrl("https://api.pairup.vn/"));
    }

    @Test
    public void missingTrailingSlashIsHandled() {
        assertEquals("ws://192.168.1.4:8080/ws", ChatRealtime.webSocketUrl("http://192.168.1.4:8080"));
    }
}

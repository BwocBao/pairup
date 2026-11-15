package com.pairup.presence;

import com.pairup.realtime.service.WebSocketSessionRegistry;
import org.springframework.stereotype.Component;

/** {@link PresenceStore} đọc từ sổ kết nối WebSocket trong RAM của máy chủ này (xem WebSocketSessionRegistry). */
@Component
public class RegistryPresenceStore implements PresenceStore {

    private final WebSocketSessionRegistry registry;

    public RegistryPresenceStore(WebSocketSessionRegistry registry) {
        this.registry = registry;
    }

    @Override
    public boolean isOnline(Long userId) {
        return registry.isOnline(userId);
    }
}

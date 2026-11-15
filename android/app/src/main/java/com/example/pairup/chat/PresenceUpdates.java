package com.example.pairup.chat;

import androidx.annotation.NonNull;
import java.util.ArrayList;
import java.util.List;

/**
 * Áp một sự kiện PRESENCE (một người bạn vừa online hoặc offline) vào danh sách cuộc trò chuyện của tab Tin nhắn. Lớp thuần (không dùng Android) để kiểm thử trên JVM.
 *
 * <p>Danh sách là bất biến: hàm trả một danh sách MỚI khi có dòng đổi, và trả CHÍNH danh sách cũ khi không có gì đổi (không có dòng của người đó, hoặc trạng thái
 * đã đúng), để người gọi biết khỏi phát lại.</p>
 */
final class PresenceUpdates {

    private PresenceUpdates() {
    }

    /** Danh sách sau khi người có mã {@code userId} chuyển sang {@code online}; mọi dòng của người đó (không phải chỉ một) đều đổi. */
    @NonNull
    static List<ChatConversation> apply(@NonNull List<ChatConversation> list, long userId, boolean online) {
        List<ChatConversation> result = null;
        for (int i = 0; i < list.size(); i++) {
            ChatConversation c = list.get(i);
            if (c.peerId == userId && c.online != online) {
                if (result == null) {
                    result = new ArrayList<>(list);
                }
                result.set(i, c.withOnline(online));
            }
        }
        return result == null ? list : result;
    }
}

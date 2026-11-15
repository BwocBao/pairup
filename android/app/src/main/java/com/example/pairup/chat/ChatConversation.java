package com.example.pairup.chat;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.Objects;

/**
 * Một cuộc trò chuyện trong tab Tin nhắn, dựng từ {@code GET /api/conversations} (xem {@link MessagesViewModel}).
 *
 * <p>{@link #unread} = true hiển thị chấm xanh dương và nội dung cuối in đậm (giống Hana trong Figma 363:1886). {@link #online} = true khi người kia là BẠN BÈ
 * đang mở app và cho phép hiện trạng thái (server quyết định, xem {@code peerOnline} của {@code GET /api/conversations}); người lạ luôn false. Cập nhật tức thì
 * bằng sự kiện PRESENCE (xem {@link PresenceUpdates}).</p>
 */
public class ChatConversation {

    /** Mã cuộc trò chuyện trên server (dùng để lấy tin, gửi tin, đã đọc, chặn). */
    public final long id;
    /** Mã người kia (so với {@code senderId} của tin để biết tin của ai). */
    public final long peerId;
    public final String name;
    public final String preview;
    public final String time;
    /** Ảnh đại diện của người kia (địa chỉ HTTPS); null nếu chưa có ảnh (hiện chữ cái đầu của tên). */
    @Nullable
    public final String avatarUrl;
    /** Ảnh tài nguyên cục bộ; 0 với dữ liệu thật. Giữ để các hộp thoại dùng chung (chặn, hủy bạn, gọi) vẫn nhận cùng kiểu tham số. */
    @DrawableRes
    public final int avatarRes;
    @Nullable
    public final String avatarLetter;
    public final boolean unread;
    public final boolean online;
    /** NONE, BLOCKED_BY_ME hoặc BLOCKED_ME. */
    @NonNull
    public final String blockStatus;
    /** NONE, REQUEST_SENT, REQUEST_RECEIVED hoặc FRIENDS. */
    @NonNull
    public final String friendStatus;

    public ChatConversation(long id, long peerId, @NonNull String name, @NonNull String preview, @NonNull String time,
                            @Nullable String avatarUrl, @Nullable String avatarLetter, boolean unread, boolean online,
                            @NonNull String blockStatus, @NonNull String friendStatus) {
        this.id = id;
        this.peerId = peerId;
        this.name = name;
        this.preview = preview;
        this.time = time;
        this.avatarUrl = avatarUrl;
        this.avatarRes = 0;
        this.avatarLetter = avatarLetter;
        this.unread = unread;
        this.online = online;
        this.blockStatus = blockStatus;
        this.friendStatus = friendStatus;
    }

    /** Bản sao với trạng thái online khác (đối tượng bất biến); trả chính nó nếu không đổi. */
    @NonNull
    public ChatConversation withOnline(boolean newOnline) {
        if (newOnline == online) {
            return this;
        }
        return new ChatConversation(id, peerId, name, preview, time, avatarUrl, avatarLetter, unread, newOnline, blockStatus, friendStatus);
    }

    /** Hai dòng giống hệt nhau về nội dung hiển thị (cho DiffUtil). */
    public boolean sameContentAs(@NonNull ChatConversation other) {
        return name.equals(other.name) && preview.equals(other.preview) && time.equals(other.time)
                && Objects.equals(avatarUrl, other.avatarUrl) && unread == other.unread && online == other.online
                && blockStatus.equals(other.blockStatus) && friendStatus.equals(other.friendStatus);
    }
}

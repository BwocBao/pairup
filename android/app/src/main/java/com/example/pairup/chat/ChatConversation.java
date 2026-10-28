package com.example.pairup.chat;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Một cuộc trò chuyện gần đây trong tab Tin nhắn.
 *
 * <p>{@link #unread} = true hiển thị chấm xanh dương và nội dung cuối in đậm
 * (giống Hana trong Figma 363:1886); {@link #online} hiển thị chấm xanh lá trên avatar.</p>
 */
public class ChatConversation {

    public final String name;
    public final String preview;
    public final String time;

    @DrawableRes
    public final int avatarRes;

    @Nullable
    public final String avatarLetter;

    public final boolean unread;
    public final boolean online;

    public ChatConversation(@NonNull String name,
                            @NonNull String preview,
                            @NonNull String time,
                            @DrawableRes int avatarRes,
                            @Nullable String avatarLetter,
                            boolean unread,
                            boolean online) {
        this.name = name;
        this.preview = preview;
        this.time = time;
        this.avatarRes = avatarRes;
        this.avatarLetter = avatarLetter;
        this.unread = unread;
        this.online = online;
    }
}

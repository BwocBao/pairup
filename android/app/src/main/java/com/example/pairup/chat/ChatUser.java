package com.example.pairup.chat;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Một người dùng trong dải "đang online" của tab Tin nhắn.
 *
 * <p>Nếu {@link #avatarRes} bằng 0 thì hiển thị avatar gradient kèm chữ cái
 * {@link #avatarLetter} (giống bạn Anna trong Figma 361:1863).</p>
 */
public class ChatUser {

    public final String name;

    @DrawableRes
    public final int avatarRes;

    @Nullable
    public final String avatarLetter;

    public ChatUser(@NonNull String name, @DrawableRes int avatarRes, @Nullable String avatarLetter) {
        this.name = name;
        this.avatarRes = avatarRes;
        this.avatarLetter = avatarLetter;
    }
}

package com.example.pairup.chat;

import android.view.View;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.R;
import com.google.android.material.imageview.ShapeableImageView;

/**
 * Gắn avatar cho item chat: ảnh thật nếu có {@code avatarRes}, ngược lại là
 * avatar gradient + chữ cái. Hai layout item dùng chung id nên dùng lại được.
 */
final class ChatAvatar {

    private ChatAvatar() {
    }

    static void bind(@NonNull View itemView, @DrawableRes int avatarRes, @Nullable String letter) {
        ShapeableImageView photo = itemView.findViewById(R.id.iv_chat_avatar);
        TextView letterView = itemView.findViewById(R.id.tv_chat_avatar_letter);

        if (avatarRes != 0) {
            photo.setImageResource(avatarRes);
            photo.setVisibility(View.VISIBLE);
            letterView.setVisibility(View.GONE);
        } else {
            photo.setVisibility(View.GONE);
            letterView.setText(letter);
            letterView.setVisibility(View.VISIBLE);
        }
    }
}

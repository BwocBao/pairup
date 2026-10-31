package com.example.pairup.core.ui;

import android.view.View;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.R;
import com.google.android.material.imageview.ShapeableImageView;

/**
 * Gắn avatar cho các màn dùng chung cặp id {@code iv_chat_avatar} /
 * {@code tv_chat_avatar_letter}: ảnh thật nếu có {@code avatarRes}, ngược lại là
 * avatar gradient + chữ cái.
 *
 * <p>Dùng ở danh sách/đoạn chat và màn gọi video (khung avatar lớn hơn nhưng
 * cùng cặp id nên chỉ cần đổi kích thước trong layout).</p>
 */
public final class ChatAvatar {

    private ChatAvatar() {
    }

    public static void bind(@NonNull View itemView, @DrawableRes int avatarRes, @Nullable String letter) {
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

    /**
     * Avatar của người dùng THẬT: ảnh từ địa chỉ {@code avatarUrl} nếu có, không thì chữ cái đầu của {@code name} trên nền màu
     * (xem {@link AvatarImages}). Cùng cặp id với {@link #bind(View, int, String)}.
     */
    public static void bind(@NonNull View itemView, @Nullable String avatarUrl, @Nullable String name) {
        ShapeableImageView photo = itemView.findViewById(R.id.iv_chat_avatar);
        TextView letterView = itemView.findViewById(R.id.tv_chat_avatar_letter);
        letterView.setVisibility(View.GONE);
        photo.setVisibility(View.VISIBLE);
        AvatarImages.bind(photo, avatarUrl, name);
    }
}

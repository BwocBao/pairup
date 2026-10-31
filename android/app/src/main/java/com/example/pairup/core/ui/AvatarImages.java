package com.example.pairup.core.ui;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.google.android.material.imageview.ShapeableImageView;

/**
 * Hiển thị ảnh đại diện thật của người dùng (địa chỉ HTTPS do server trả) bằng Glide; chưa có ảnh ({@code url} null hoặc rỗng) thì hiện
 * chữ cái đầu của tên trên nền màu ({@link LetterAvatarDrawable}). Lúc đang tải và khi tải lỗi cũng hiện chữ cái đó.
 *
 * <p>Địa chỉ ảnh ĐỔI sau mỗi lần tải ảnh mới lên (server gắn số phiên bản), nên Glide không bị dính ảnh cũ trong bộ nhớ đệm.</p>
 */
public final class AvatarImages {

    private AvatarImages() {
    }

    public static void bind(@NonNull ShapeableImageView view, @Nullable String url, @Nullable String name) {
        LetterAvatarDrawable letter = new LetterAvatarDrawable(name);
        if (url == null || url.isEmpty()) {
            Glide.with(view).clear(view);
            view.setImageDrawable(letter);
            return;
        }
        Glide.with(view).load(url).placeholder(letter).error(letter).centerCrop().into(view);
    }
}

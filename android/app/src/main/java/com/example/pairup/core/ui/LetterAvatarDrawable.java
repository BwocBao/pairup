package com.example.pairup.core.ui;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Ảnh đại diện mặc định khi người dùng chưa có ảnh: nền màu + chữ cái đầu của tên (ví dụ "An" -> "A").
 * Màu chọn theo tên nên cùng một người luôn cùng màu. Vẽ kín hình chữ nhật; khung bo tròn do ShapeableImageView cắt.
 */
public final class LetterAvatarDrawable extends Drawable {

    private static final int[] COLORS = {
            0xFF8B4FE8, 0xFFE8509F, 0xFF3C4AA6, 0xFF2BA6A0, 0xFFE8884F, 0xFF5B8DEF
    };

    private final String letter;
    private final int color;
    private final Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

    public LetterAvatarDrawable(@Nullable String name) {
        this.letter = initialOf(name);
        this.color = colorFor(name);
        background.setColor(color);
        text.setColor(Color.WHITE);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setTextAlign(Paint.Align.CENTER);
    }

    /** Chữ cái đầu viết hoa của tên (bỏ khoảng trắng đầu); tên rỗng thì "?". */
    static String initialOf(@Nullable String name) {
        if (name == null) {
            return "?";
        }
        String trimmed = name.trim();
        if (trimmed.isEmpty()) {
            return "?";
        }
        int first = trimmed.codePointAt(0);
        return new String(Character.toChars(first)).toUpperCase(Locale.ROOT);
    }

    /** Màu cố định theo tên (không đổi giữa các lần mở app). */
    static int colorFor(@Nullable String name) {
        if (name == null || name.trim().isEmpty()) {
            return COLORS[0];
        }
        return COLORS[Math.floorMod(name.trim().toLowerCase(Locale.ROOT).hashCode(), COLORS.length)];
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect b = getBounds();
        canvas.drawRect(b, background);
        text.setTextSize(b.height() * 0.45f);
        float baseline = b.exactCenterY() - (text.descent() + text.ascent()) / 2f;
        canvas.drawText(letter, b.exactCenterX(), baseline, text);
    }

    @Override
    public void setAlpha(int alpha) {
        background.setAlpha(alpha);
        text.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        background.setColorFilter(colorFilter);
        text.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.OPAQUE;
    }
}

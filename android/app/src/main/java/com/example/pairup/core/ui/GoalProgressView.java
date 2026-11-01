package com.example.pairup.core.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.pairup.R;

/**
 * Thanh tiến độ mục tiêu của tab Trang chủ - Figma 365:2037.
 *
 * <p>Vẽ gradient #8B52EB -> #FF5CAA cho toàn bộ thanh rồi phủ #1E1853 @ 80% lên
 * phần chưa luyện, đúng cách Figma dựng (một thanh gradient + lớp phủ bên phải).</p>
 */
public class GoalProgressView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private final int startColor;
    private final int endColor;
    private final int overlayColor;
    private float ratio;

    public GoalProgressView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        startColor = ContextCompat.getColor(context, R.color.accent_purple);
        endColor = ContextCompat.getColor(context, R.color.accent_pink);
        overlayColor = ContextCompat.getColor(context, R.color.home_goal_track_overlay);
    }

    /** @param done số phút đã luyện, {@code target} mục tiêu trong ngày (phút). */
    public void setProgress(int done, int target) {
        ratio = target <= 0 ? 0f : Math.max(0f, Math.min(1f, done / (float) target));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float width = getWidth();
        float height = getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        float radius = height / 2f;
        bounds.set(0f, 0f, width, height);

        paint.setShader(new LinearGradient(0f, 0f, width, 0f,
                startColor, endColor, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(bounds, radius, radius, paint);

        if (ratio < 1f) {
            canvas.save();
            canvas.clipRect(width * ratio, 0f, width, height);
            paint.setShader(null);
            paint.setColor(overlayColor);
            canvas.drawRoundRect(bounds, radius, radius, paint);
            canvas.restore();
        }
    }
}

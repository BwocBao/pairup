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
 * Vòng tiến độ mục tiêu - Figma 299:2085 / 299:2390.
 *
 * <p>ProgressBar mặc định không cắt được cung tròn nên phải tự vẽ: nền vòng
 * #EC4899 @ 30% + cung gradient #8B5CF6 -> #FF5CAA, bắt đầu ở đỉnh và chạy theo
 * chiều kim đồng hồ.</p>
 */
public class RingProgressView extends View {

    private static final float START_ANGLE = -90f;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arcBounds = new RectF();
    private final float strokeWidth;
    private float ratio;

    public RingProgressView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        strokeWidth = 12f * getResources().getDisplayMetrics().density;

        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeWidth(strokeWidth);
        trackPaint.setColor(ContextCompat.getColor(context, R.color.goal_ring_track));

        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeWidth(strokeWidth);
        arcPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    /** @param done số phút đã luyện, {@code target} mục tiêu trong ngày (phút). */
    public void setProgress(int done, int target) {
        ratio = target <= 0 ? 0f : Math.max(0f, Math.min(1f, done / (float) target));
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float inset = strokeWidth / 2f;
        arcBounds.set(inset, inset, w - inset, h - inset);
        arcPaint.setShader(new LinearGradient(0f, 0f, w, h,
                ContextCompat.getColor(getContext(), R.color.accent_purple),
                ContextCompat.getColor(getContext(), R.color.accent_pink),
                Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float radius = Math.min(arcBounds.width(), arcBounds.height()) / 2f;
        canvas.drawCircle(arcBounds.centerX(), arcBounds.centerY(), radius, trackPaint);
        if (ratio > 0f) {
            canvas.drawArc(arcBounds, START_ANGLE, 360f * ratio, false, arcPaint);
        }
    }
}

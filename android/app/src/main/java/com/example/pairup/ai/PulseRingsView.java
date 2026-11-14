package com.example.pairup.ai;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.R;

/**
 * Vòng tròn đồng tâm toả ra từ tâm view (dùng cho biểu tượng robot khi AI đọc và biểu tượng
 * não ở màn "Đang phân tích...").
 *
 * <p>Ba vòng chạy lệch pha nhau, bán kính tăng dần và mờ dần. View chỉ vẽ khi {@link #start()}
 * được gọi, nên không tốn khung hình khi AI không nói.</p>
 */
public final class PulseRingsView extends View {

    private static final int RING_COUNT = 3;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float innerFraction;
    private final float maxAlpha;
    private final long duration;

    @Nullable
    private ValueAnimator animator;
    private float phase;
    private boolean active;

    public PulseRingsView(@NonNull Context context) {
        this(context, null);
    }

    public PulseRingsView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public PulseRingsView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        float strokeWidth;
        int color;
        float inner;
        float alpha;
        int millis;
        if (attrs != null) {
            TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.PulseRingsView);
            color = a.getColor(R.styleable.PulseRingsView_pulseColor, Color.WHITE);
            strokeWidth = a.getDimension(R.styleable.PulseRingsView_pulseStrokeWidth, dp(2f));
            inner = a.getFloat(R.styleable.PulseRingsView_pulseInnerFraction, 0.35f);
            alpha = a.getFloat(R.styleable.PulseRingsView_pulseMaxAlpha, 0.5f);
            millis = a.getInt(R.styleable.PulseRingsView_pulseDuration, 2400);
            a.recycle();
        } else {
            color = Color.WHITE;
            strokeWidth = dp(2f);
            inner = 0.35f;
            alpha = 0.5f;
            millis = 2400;
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(strokeWidth);
        paint.setColor(color);
        innerFraction = Math.max(0f, Math.min(inner, 0.95f));
        maxAlpha = Math.max(0f, Math.min(alpha, 1f));
        duration = Math.max(600, millis);
        setVisibility(INVISIBLE);
    }

    /** Bắt đầu hiệu ứng; gọi lặp lại khi đang chạy thì không làm gì. */
    public void start() {
        if (active) {
            return;
        }
        active = true;
        setVisibility(VISIBLE);
        ensureAnimator();
        if (animator != null) {
            animator.start();
        }
    }

    /** Dừng và ẩn các vòng ngay lập tức. */
    public void stop() {
        active = false;
        if (animator != null) {
            animator.cancel();
        }
        phase = 0f;
        setVisibility(INVISIBLE);
        invalidate();
    }

    public boolean isPulsing() {
        return active;
    }

    public void setRingColor(@ColorInt int color) {
        paint.setColor(color);
        invalidate();
    }

    private void ensureAnimator() {
        if (animator != null) {
            return;
        }
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(duration);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(animation -> {
            phase = (float) animation.getAnimatedValue();
            invalidate();
        });
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (!active) {
            return;
        }
        float centerX = getWidth() / 2f;
        float centerY = getHeight() / 2f;
        float maxRadius = Math.min(getWidth(), getHeight()) / 2f - paint.getStrokeWidth() / 2f;
        float minRadius = maxRadius * innerFraction;
        if (maxRadius <= minRadius) {
            return;
        }
        int baseAlpha = paint.getAlpha();
        for (int i = 0; i < RING_COUNT; i++) {
            float progress = (phase + (float) i / RING_COUNT) % 1f;
            float radius = minRadius + (maxRadius - minRadius) * progress;
            int alpha = (int) ((1f - progress) * maxAlpha * 255f);
            paint.setAlpha(Math.max(0, Math.min(alpha, 255)));
            canvas.drawCircle(centerX, centerY, radius, paint);
        }
        paint.setAlpha(baseAlpha);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) {
            animator.cancel();
        }
        active = false;
        super.onDetachedFromWindow();
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}

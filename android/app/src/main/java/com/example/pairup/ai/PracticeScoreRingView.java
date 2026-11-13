package com.example.pairup.ai;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.pairup.R;

/**
 * Vòng điểm của màn kết quả - Figma 421:3534.
 *
 * <p>Vẽ một cung tiến trình bắt đầu từ 12 giờ theo chiều kim đồng hồ, độ dài theo điểm số
 * (0-100), nền là vòng mờ cùng màu hồng. Số điểm nằm trong TextView phủ lên giữa vòng.</p>
 */
public class PracticeScoreRingView extends View {

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();

    private float animatedRatio;
    private ValueAnimator animator;

    public PracticeScoreRingView(Context context) {
        this(context, null);
    }

    public PracticeScoreRingView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public PracticeScoreRingView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setColor(ContextCompat.getColor(context, R.color.practice_ring_track));
        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeCap(Paint.Cap.ROUND);
        arcPaint.setColor(ContextCompat.getColor(context, R.color.practice_ring_arc));
    }

    /** Cập nhật điểm và chạy hoạt ảnh quét cung từ 0 đến {@code score}/100. */
    public void setScore(int score) {
        float target = Math.max(0f, Math.min(1f, score / 100f));
        if (animator != null) {
            animator.cancel();
        }
        animator = ValueAnimator.ofFloat(0f, target);
        animator.setDuration(700L);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(animation -> {
            animatedRatio = (float) animation.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float size = Math.min(w, h);
        float stroke = size * 0.115f;
        trackPaint.setStrokeWidth(stroke);
        arcPaint.setStrokeWidth(stroke);
        float inset = stroke / 2f;
        bounds.set(inset, inset, w - inset, h - inset);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawOval(bounds, trackPaint);
        if (animatedRatio > 0f) {
            canvas.drawArc(bounds, -90f, 360f * animatedRatio, false, arcPaint);
        }
    }
}

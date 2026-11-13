package com.example.pairup.ai;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.pairup.R;

/**
 * Sóng âm thanh khi người học đang nói - Figma 417:3118.
 *
 * <p>32 thanh bo tròn, gradient hồng (#EC4899) ở trên xuống cam (#FF8A00). Mức âm lượng
 * được đẩy vào từ {@code onRmsChanged} của SpeechRecognizer; các thanh trượt dần sang trái
 * và tự hạ xuống khi im lặng.</p>
 */
public class WaveformView extends View {

    private static final int BAR_COUNT = 32;
    private static final long FRAME_MS = 80L;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF barRect = new RectF();
    private final float[] bars = new float[BAR_COUNT];

    private float currentLevel;
    private float minBarHeight;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            currentLevel *= 0.72f;
            push(currentLevel);
            invalidate();
            if (isAttachedToWindow()) {
                postDelayed(this, FRAME_MS);
            }
        }
    };

    public WaveformView(Context context) {
        this(context, null);
    }

    public WaveformView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public WaveformView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        minBarHeight = 3f * getResources().getDisplayMetrics().density;
        paint.setStyle(Paint.Style.FILL);
    }

    /** Đẩy mức âm lượng mới vào sóng. {@code rms} là dB từ SpeechRecognizer (khoảng -2..10). */
    public void setLevel(float rms) {
        float normalized = (rms + 2f) / 12f;
        normalized = Math.max(0f, Math.min(1f, normalized));
        currentLevel = Math.max(currentLevel * 0.55f, normalized);
        push(currentLevel);
        invalidate();
    }

    /** Xoá sóng khi bắt đầu / kết thúc lượt nói. */
    public void reset() {
        currentLevel = 0f;
        for (int i = 0; i < BAR_COUNT; i++) {
            bars[i] = 0f;
        }
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        int top = ContextCompat.getColor(getContext(), R.color.practice_wave_top);
        int bottom = ContextCompat.getColor(getContext(), R.color.practice_wave_bottom);
        paint.setShader(new LinearGradient(0f, 0f, 0f, h, top, bottom, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        postDelayed(ticker, FRAME_MS);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(ticker);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        float slot = width / (float) BAR_COUNT;
        float barWidth = slot * 0.62f;
        float radius = barWidth / 2f;
        float centerY = height / 2f;
        for (int i = 0; i < BAR_COUNT; i++) {
            float level = Math.max(0f, Math.min(1f, bars[i]));
            float barHeight = minBarHeight + level * (height - minBarHeight);
            float left = i * slot + (slot - barWidth) / 2f;
            barRect.set(left, centerY - barHeight / 2f, left + barWidth, centerY + barHeight / 2f);
            canvas.drawRoundRect(barRect, radius, radius, paint);
        }
    }

    private void push(float level) {
        System.arraycopy(bars, 1, bars, 0, BAR_COUNT - 1);
        bars[BAR_COUNT - 1] = level;
    }
}

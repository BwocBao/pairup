package com.example.pairup.progress;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.pairup.progress.ProgressStats.Bar;
import java.util.ArrayList;
import java.util.List;

/**
 * Biểu đồ cột số phút nói (Figma 287:1110): mỗi cột một ngày (hoặc một tuần), nhãn bên dưới, đường đứt nét "Mục tiêu N'" nếu có mục tiêu,
 * cột của hôm nay có viền. Tự vẽ bằng Canvas nên không cần thư viện biểu đồ. Cột cao theo tỉ lệ với cột lớn nhất (hoặc mục tiêu nếu lớn hơn),
 * cột 0 phút vẫn vẽ một vạch mảnh để người dùng thấy ngày đó có mặt.
 */
public class BarChartView extends View {

    private static final float LABEL_SIZE_SP = 11f;
    private static final float GOAL_SIZE_SP = 10f;

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint goalPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint goalTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private List<Bar> bars = new ArrayList<>();
    private int goalMinutes;
    private String goalLabel = "";

    public BarChartView(Context context) {
        this(context, null);
    }

    public BarChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        float density = getResources().getDisplayMetrics().density;
        float scaledDensity = getResources().getDisplayMetrics().scaledDensity;

        outlinePaint.setStyle(Paint.Style.STROKE);
        outlinePaint.setStrokeWidth(2f * density);
        outlinePaint.setColor(0xFFF5A623);                    // viền cam của cột hôm nay (Figma)

        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTextSize(LABEL_SIZE_SP * scaledDensity);
        labelPaint.setColor(0xFFC9C3E6);

        goalPaint.setStyle(Paint.Style.STROKE);
        goalPaint.setStrokeWidth(1f * density);
        goalPaint.setColor(0xFFF5A623);
        goalPaint.setPathEffect(new DashPathEffect(new float[] {4f * density, 4f * density}, 0));

        goalTextPaint.setTextAlign(Paint.Align.RIGHT);
        goalTextPaint.setTextSize(GOAL_SIZE_SP * scaledDensity);
        goalTextPaint.setColor(0xFFF5A623);
    }

    /**
     * Đặt dữ liệu và vẽ lại.
     * @param goalMinutes mục tiêu mỗi ngày (phút) để vẽ đường đứt nét; 0 hoặc âm thì không vẽ đường
     * @param goalText    chữ đặt cạnh đường mục tiêu, ví dụ "Mục tiêu 10'"
     */
    public void setBars(@NonNull List<Bar> bars, int goalMinutes, @NonNull String goalText) {
        this.bars = new ArrayList<>(bars);
        this.goalMinutes = goalMinutes;
        this.goalLabel = goalText;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int defaultHeight = (int) (190 * getResources().getDisplayMetrics().density);
        setMeasuredDimension(resolveSize(getSuggestedMinimumWidth(), widthMeasureSpec), resolveSize(defaultHeight, heightMeasureSpec));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (bars.isEmpty()) {
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        float labelHeight = labelPaint.getTextSize() + 8f * density;
        float top = 18f * density;                                    // chừa chỗ cho chữ "Mục tiêu"
        float bottom = getHeight() - labelHeight;
        float chartHeight = Math.max(1f, bottom - top);
        int max = ProgressStats.maxMinutes(bars, goalMinutes);

        float slot = getWidth() / (float) bars.size();
        float barWidth = Math.min(slot * 0.62f, 34f * density);
        float radius = Math.min(6f * density, barWidth / 2f);
        // Cột dày (tab Tháng, nhiều cột) thì nhãn thưa ra: chỉ ghi nhãn mỗi vài cột để khỏi chồng chữ
        int labelEvery = bars.size() > 14 ? 5 : bars.size() > 8 ? 2 : 1;

        for (int i = 0; i < bars.size(); i++) {
            Bar bar = bars.get(i);
            float cx = slot * (i + 0.5f);
            float h = bar.minutes <= 0 ? 2f * density : Math.max(3f * density, chartHeight * bar.minutes / max);
            rect.set(cx - barWidth / 2f, bottom - h, cx + barWidth / 2f, bottom);
            barPaint.setShader(new LinearGradient(0, rect.top, 0, rect.bottom, 0xFFEC4899, 0xFF8B52EB, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(rect, radius, radius, barPaint);
            if (bar.highlight) {
                canvas.drawRoundRect(rect, radius, radius, outlinePaint);
            }
            if (i % labelEvery == 0 || i == bars.size() - 1) {
                labelPaint.setFakeBoldText(bar.highlight);
                canvas.drawText(bar.label, cx, getHeight() - 6f * density, labelPaint);
            }
        }

        if (goalMinutes > 0) {
            float y = bottom - chartHeight * goalMinutes / max;
            canvas.drawLine(0, y, getWidth(), y, goalPaint);
            canvas.drawText(goalLabel, getWidth(), y - 4f * density, goalTextPaint);
        }
    }
}

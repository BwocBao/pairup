package com.example.pairup.core.ui;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;

/**
 * Ảnh cho màn xem ảnh trong đoạn chat: chụm hai ngón để phóng to / thu nhỏ, kéo một ngón để di
 * chuyển khi ảnh đã phóng to, chạm đúp để phóng to gấp đôi rồi thu nhỏ lại. Ảnh luôn được canh
 * giữa khung và không bị kéo ra ngoài khung.
 *
 * <p>Dùng {@code android:scaleType="matrix"}: vị trí và tỉ lệ do lớp này tự tính từ kích thước
 * ảnh gốc (fit center), nên ảnh nhỏ hay lớn đều hiện trọn vẹn lúc mới mở.</p>
 */
public class ZoomableImageView extends AppCompatImageView {

    /** Mức phóng to tối đa so với kích thước vừa khung. */
    private static final float MAX_ZOOM = 4f;
    /** Mức phóng to khi chạm đúp. */
    private static final float DOUBLE_TAP_ZOOM = 2.5f;

    private final Matrix matrix = new Matrix();
    /** Ma trận "vừa khung, canh giữa" - mốc thu nhỏ nhất và cũng là vị trí khi đặt lại. */
    private final Matrix baseMatrix = new Matrix();
    private final RectF imageRect = new RectF();
    private final float[] values = new float[9];

    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector tapDetector;

    private float lastX;
    private float lastY;
    private boolean dragging;

    public ZoomableImageView(@NonNull Context context) {
        this(context, null);
    }

    public ZoomableImageView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public ZoomableImageView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setScaleType(ScaleType.MATRIX);

        scaleDetector = new ScaleGestureDetector(context,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(@NonNull ScaleGestureDetector detector) {
                        zoomBy(detector.getScaleFactor(), detector.getFocusX(), detector.getFocusY());
                        return true;
                    }
                });

        tapDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDoubleTap(@NonNull MotionEvent e) {
                toggleZoom(e.getX(), e.getY());
                return true;
            }
        });
    }

    @Override
    public void setImageDrawable(@Nullable Drawable drawable) {
        super.setImageDrawable(drawable);
        resetMatrix();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        resetMatrix();
    }

    /** Đưa ảnh về vừa khung và canh giữa (mức thu nhỏ nhất). */
    public void resetMatrix() {
        Drawable drawable = getDrawable();
        int viewWidth = getWidth();
        int viewHeight = getHeight();
        if (drawable == null || viewWidth == 0 || viewHeight == 0) {
            matrix.reset();
            baseMatrix.reset();
            setImageMatrix(matrix);
            return;
        }
        int imageWidth = drawable.getIntrinsicWidth();
        int imageHeight = drawable.getIntrinsicHeight();
        if (imageWidth <= 0 || imageHeight <= 0) {
            return;
        }

        float scale = Math.min(viewWidth / (float) imageWidth, viewHeight / (float) imageHeight);
        baseMatrix.reset();
        baseMatrix.postScale(scale, scale);
        baseMatrix.postTranslate((viewWidth - imageWidth * scale) / 2f,
                (viewHeight - imageHeight * scale) / 2f);

        matrix.set(baseMatrix);
        setImageMatrix(matrix);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (getDrawable() == null) {
            return super.onTouchEvent(event);
        }

        scaleDetector.onTouchEvent(event);
        tapDetector.onTouchEvent(event);

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = event.getX();
                lastY = event.getY();
                dragging = true;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                dragging = false;            // đã chuyển sang chụm hai ngón
                break;
            case MotionEvent.ACTION_POINTER_UP: {
                // Bỏ một ngón: lấy lại mốc kéo từ ngón còn lại để ảnh không bị nhảy.
                int remaining = event.getActionIndex() == 0 ? 1 : 0;
                lastX = event.getX(remaining);
                lastY = event.getY(remaining);
                dragging = !scaleDetector.isInProgress();
                break;
            }
            case MotionEvent.ACTION_MOVE:
                if (dragging && !scaleDetector.isInProgress() && event.getPointerCount() == 1) {
                    float dx = event.getX() - lastX;
                    float dy = event.getY() - lastY;
                    matrix.postTranslate(dx, dy);
                    constrain();
                    setImageMatrix(matrix);
                }
                lastX = event.getX();
                lastY = event.getY();
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                break;
            default:
                break;
        }
        return true;
    }

    private void zoomBy(float factor, float focusX, float focusY) {
        float scale = currentScale();
        float base = baseScale();
        if (base <= 0f) {
            return;
        }
        float target = clamp(scale * factor, base, base * MAX_ZOOM);
        float applied = target / scale;
        matrix.postScale(applied, applied, focusX, focusY);
        constrain();
        setImageMatrix(matrix);
    }

    private void toggleZoom(float x, float y) {
        float scale = currentScale();
        float base = baseScale();
        if (base <= 0f) {
            return;
        }
        if (scale > base * 1.05f) {
            matrix.set(baseMatrix);
        } else {
            float target = base * DOUBLE_TAP_ZOOM;
            matrix.postScale(target / scale, target / scale, x, y);
        }
        constrain();
        setImageMatrix(matrix);
    }

    /** Giữ tỉ lệ trong khoảng cho phép và kéo ảnh về trong khung (canh giữa nếu ảnh nhỏ hơn khung). */
    private void constrain() {
        Drawable drawable = getDrawable();
        if (drawable == null) {
            return;
        }
        int imageWidth = drawable.getIntrinsicWidth();
        int imageHeight = drawable.getIntrinsicHeight();
        if (imageWidth <= 0 || imageHeight <= 0) {
            return;
        }

        float base = baseScale();
        float scale = currentScale();
        if (base > 0f) {
            if (scale < base) {
                float fix = base / scale;
                matrix.postScale(fix, fix, getWidth() / 2f, getHeight() / 2f);
            } else if (scale > base * MAX_ZOOM) {
                float fix = base * MAX_ZOOM / scale;
                matrix.postScale(fix, fix, getWidth() / 2f, getHeight() / 2f);
            }
        }

        imageRect.set(0f, 0f, imageWidth, imageHeight);
        matrix.mapRect(imageRect);

        float dx = 0f;
        if (imageRect.width() <= getWidth()) {
            dx = getWidth() / 2f - imageRect.centerX();
        } else if (imageRect.left > 0f) {
            dx = -imageRect.left;
        } else if (imageRect.right < getWidth()) {
            dx = getWidth() - imageRect.right;
        }

        float dy = 0f;
        if (imageRect.height() <= getHeight()) {
            dy = getHeight() / 2f - imageRect.centerY();
        } else if (imageRect.top > 0f) {
            dy = -imageRect.top;
        } else if (imageRect.bottom < getHeight()) {
            dy = getHeight() - imageRect.bottom;
        }

        if (dx != 0f || dy != 0f) {
            matrix.postTranslate(dx, dy);
        }
    }

    private float currentScale() {
        matrix.getValues(values);
        return values[Matrix.MSCALE_X];
    }

    private float baseScale() {
        baseMatrix.getValues(values);
        return values[Matrix.MSCALE_X];
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}

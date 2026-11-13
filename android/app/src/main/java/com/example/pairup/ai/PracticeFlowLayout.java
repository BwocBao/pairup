package com.example.pairup.ai;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Khung xếp các chip từ vựng thành nhiều dòng, tự xuống dòng khi hết chỗ.
 *
 * <p>Figma 421:3563 hiển thị các chip trên một hàng; chủ đề có nhiều từ hơn thì xuống dòng
 * thay vì bị cắt ở mép phải.</p>
 */
public class PracticeFlowLayout extends ViewGroup {

    private final int lineSpacing;

    public PracticeFlowLayout(Context context) {
        this(context, null);
    }

    public PracticeFlowLayout(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public PracticeFlowLayout(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        lineSpacing = Math.round(8f * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        int available = Math.max(0, widthSize - getPaddingLeft() - getPaddingRight());

        int rowWidth = 0;
        int rowHeight = 0;
        int totalHeight = 0;
        int widestRow = 0;

        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) {
                continue;
            }
            measureChildWithMargins(child, widthMeasureSpec, 0, heightMeasureSpec, 0);
            MarginLayoutParams lp = (MarginLayoutParams) child.getLayoutParams();
            int childWidth = child.getMeasuredWidth() + lp.leftMargin + lp.rightMargin;
            int childHeight = child.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;

            if (rowWidth > 0 && rowWidth + childWidth > available) {
                widestRow = Math.max(widestRow, rowWidth);
                totalHeight += rowHeight + lineSpacing;
                rowWidth = 0;
                rowHeight = 0;
            }
            rowWidth += childWidth;
            rowHeight = Math.max(rowHeight, childHeight);
        }
        widestRow = Math.max(widestRow, rowWidth);
        totalHeight += rowHeight;

        int width = widthSize;
        if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.EXACTLY) {
            width = widestRow + getPaddingLeft() + getPaddingRight();
        }
        setMeasuredDimension(width,
                totalHeight + getPaddingTop() + getPaddingBottom());
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int available = Math.max(0, getWidth() - getPaddingLeft() - getPaddingRight());
        int x = getPaddingLeft();
        int y = getPaddingTop();
        int rowHeight = 0;

        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) {
                continue;
            }
            MarginLayoutParams lp = (MarginLayoutParams) child.getLayoutParams();
            int childWidth = child.getMeasuredWidth() + lp.leftMargin + lp.rightMargin;
            int childHeight = child.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;

            if (x > getPaddingLeft() && x + childWidth > getPaddingLeft() + available) {
                x = getPaddingLeft();
                y += rowHeight + lineSpacing;
                rowHeight = 0;
            }
            child.layout(x + lp.leftMargin, y + lp.topMargin,
                    x + lp.leftMargin + child.getMeasuredWidth(),
                    y + lp.topMargin + child.getMeasuredHeight());
            x += childWidth;
            rowHeight = Math.max(rowHeight, childHeight);
        }
    }

    @Override
    protected LayoutParams generateDefaultLayoutParams() {
        return new MarginLayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }

    @Override
    public LayoutParams generateLayoutParams(AttributeSet attrs) {
        return new MarginLayoutParams(getContext(), attrs);
    }

    @Override
    protected LayoutParams generateLayoutParams(@NonNull LayoutParams p) {
        return new MarginLayoutParams(p);
    }

    @Override
    protected boolean checkLayoutParams(LayoutParams p) {
        return p instanceof MarginLayoutParams;
    }
}

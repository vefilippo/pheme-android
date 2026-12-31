package com.limelight.streammenu;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import com.limelight.R;

/**
 * Equal columns, as many as fit, filled row by row. What is in one row gets the same height. When not everything fits
 * in one row, the rows are kept about equally full.
 */
public class ColumnsLayout extends ViewGroup {
    private final int gap;
    private int minColumnWidth;
    private int rowGap;
    private int columns = 1;

    public ColumnsLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
        gap = rowGap = getResources().getDimensionPixelSize(R.dimen.stream_menu_gap);
        minColumnWidth = getResources().getDimensionPixelSize(R.dimen.stream_menu_tile_min_width);
    }

    ColumnsLayout(Context context, int minColumnWidth, int rowGap) {
        this(context, null);
        this.minColumnWidth = minColumnWidth;
        this.rowGap = rowGap;
        setClipChildren(false);
        setClipToPadding(false);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int inside = width - getPaddingLeft() - getPaddingRight();
        int count = getChildCount();
        columns = Math.max(1, Math.min(count, (inside + gap) / (minColumnWidth + gap)));
        int rows = (count + columns - 1) / columns;
        if (rows > 0) columns = (count + rows - 1) / rows;

        int columnWidth = MeasureSpec.makeMeasureSpec(Math.max(0, (inside - gap * (columns - 1)) / columns), MeasureSpec.EXACTLY);
        int height = getPaddingTop() + getPaddingBottom() + rowGap * Math.max(0, rows - 1);
        for (int first = 0; first < count; first += columns) {
            int end = Math.min(count, first + columns), tallest = 0;
            for (int i = first; i < end; i++) {
                getChildAt(i).measure(columnWidth, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                tallest = Math.max(tallest, getChildAt(i).getMeasuredHeight());
            }
            for (int i = first; i < end; i++) {
                getChildAt(i).measure(columnWidth, MeasureSpec.makeMeasureSpec(tallest, MeasureSpec.EXACTLY));
            }
            height += tallest;
        }
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int y = getPaddingTop();
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            int before = (i % columns) * (child.getMeasuredWidth() + gap);
            int x = rtl ? right - left - getPaddingRight() - before - child.getMeasuredWidth() : getPaddingLeft() + before;
            child.layout(x, y, x + child.getMeasuredWidth(), y + child.getMeasuredHeight());
            if (i % columns == columns - 1) y += child.getMeasuredHeight() + rowGap;
        }
    }
}

package com.limelight.ui.kit;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.annotation.Nullable;

import com.limelight.R;

/**
 * A card with a title, something that scrolls, and buttons as its last child. With enough height only the middle scrolls.
 * When too little of it would be left, as on a phone held sideways with large text or the keyboard open, the title, and
 * an error below the middle, scroll with it, and the buttons stand closer. The rest stays where it is. What scrolls is a
 * vertical LinearLayout in a ScrollView.
 */
public class TextCard extends SheetCard {
    private final int titleId, errorId;
    private final int enough, tightPadding;

    private View title, buttons;
    @Nullable
    private View error;
    private ScrollView scroller;
    private LinearLayout content;
    /** Whether the error has its place outside what scrolls, if there is room. */
    private boolean errorMoves;
    private int gap, buttonsTop, buttonsBottom;

    private boolean crowded, moved, showsError;

    public TextCard(Context context, AttributeSet attrs) {
        super(context, attrs);
        TypedArray values = context.obtainStyledAttributes(attrs, R.styleable.TextCard);
        titleId = values.getResourceId(R.styleable.TextCard_opTitle, 0);
        errorId = values.getResourceId(R.styleable.TextCard_opError, 0);
        values.recycle();
        enough = getResources().getDimensionPixelSize(R.dimen.op_text_room);
        tightPadding = getResources().getDimensionPixelSize(R.dimen.op_focus_room);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        title = findViewById(titleId);
        error = errorId == 0 ? null : findViewById(errorId);
        errorMoves = error != null && error.getParent() == this;
        for (int i = 0; i < getChildCount(); i++) {
            if (getChildAt(i) instanceof ScrollView) {
                scroller = (ScrollView) getChildAt(i);
            }
        }
        content = (LinearLayout) scroller.getChildAt(0);
        gap = ((LayoutParams) scroller.getLayoutParams()).topMargin;
        buttons = getChildAt(getChildCount() - 1);
        buttonsTop = buttons.getPaddingTop();
        buttonsBottom = buttons.getPaddingBottom();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        super.onMeasure(widthSpec, heightSpec);
        boolean now = isCrowded(heightSpec);
        if (now != crowded) {
            arrange(now);
            super.onMeasure(widthSpec, heightSpec);
        }
    }

    /** Whether the middle would get too little with everything in its usual place, wherever things are at the moment. */
    private boolean isCrowded(int heightSpec) {
        if (MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED) {
            return false;
        }
        int needed = content.getMeasuredHeight();
        int room = scroller.getMeasuredHeight() + Math.max(0, MeasureSpec.getSize(heightSpec) - getMeasuredHeight());
        if (crowded) {
            int guests = title.getMeasuredHeight() + gap + (errorMoves && error.getVisibility() != GONE ? error.getMeasuredHeight() : 0);
            needed -= guests;
            room -= guests + buttonsTop + buttonsBottom - 2 * tightPadding;
        }
        return needed > room && room < enough;
    }

    private void arrange(boolean crowded) {
        this.crowded = crowded;
        moved = true;
        move(title, crowded ? content : this, 0);
        ((LayoutParams) title.getLayoutParams()).bottomMargin = crowded ? gap : 0;
        ((LayoutParams) scroller.getLayoutParams()).topMargin = crowded ? 0 : gap;
        if (errorMoves) {
            move(error, crowded ? content : this, crowded ? content.getChildCount() : indexOfChild(buttons));
        }
        buttons.setPadding(buttons.getPaddingLeft(), crowded ? tightPadding : buttonsTop,
                buttons.getPaddingRight(), crowded ? tightPadding : buttonsBottom);
    }

    private static void move(View view, ViewGroup to, int index) {
        ((ViewGroup) view.getParent()).removeView(view);
        to.addView(view, index);
    }

    /** Call when the error has a new text: it is scrolled into sight if needed. */
    public void showError() {
        showsError = true;
        requestLayout();
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        View focused = changed || moved || showsError ? scroller.findFocus() : null;
        if (focused != null) {
            scrollTo(focused);
        }
        if (showsError && error != null && error.getVisibility() == VISIBLE) {
            scrollTo(error);
        }
        moved = showsError = false;
    }

    private static void scrollTo(View view) {
        view.requestRectangleOnScreen(new Rect(0, 0, view.getWidth(), view.getHeight()), true);
    }
}
